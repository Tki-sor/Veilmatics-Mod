package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.CrankTravel;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.function.IntUnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// Paid lift travel within a surveyed vertical guide. The surrounding press
/// cabinet owns the real carrying slot, verifies both stations and the swept
/// space, and makes the inventory handoff. This makes the motor indifferent
/// to whether a level feeds a die or unloads an already processed piece.
public final class PressLiftDrum {
    public static final int STEP_J=CrankTravel.TOOTH_J;
    public static final int WINDOW=PowerWindow.TICKS;
    private static final int ALIGN_TICKS=4;
    private static final int GRIP_TICKS=4;
    private static final int MAX_SPAN=24;
    private static final int NO_WAIT=0, POWER_WAIT=1, PHYSICAL_WAIT=2, CONTROL_WAIT=3, SUPPLY_CUT=4;

    public enum Phase { PARKED, GRIPPING, RUNNING, BRAKING, ALIGNING, STARVED, OBSTRUCTED, SWITCHED_OFF, LANDED }

    /// The renderer runs from previousY to paidY over one real power window.
    /// A failed step has no new displacement. Reversing a journey reverses
    /// the signed rope change, derived from the same absolute carriage Y.
    public record Pose(double previousY,double paidY,long measuredAt,int span,Phase phase,boolean loaded) {
        public double y(double now) {
            if(previousY==paidY)return paidY;
            double t=Math.max(0,Math.min(1,(now-measuredAt)/WINDOW));
            return previousY+(paidY-previousY)*t;
        }
        public int previousQ(){return (int)Math.round(previousY*256);}
        public int paidQ(){return (int)Math.round(paidY*256);}
        public double rope(double drumY,double now){return Math.max(0,drumY-y(now));}
        public double winding(double drumY,double spoolRadius,double now){return -rope(drumY,now)/Math.max(.0625,spoolRadius);}
    }
    /// The settled ride's figures exclude a blocked receiver after alignment.
    /// Motion is the real wound travel time; elapsed also includes engagement,
    /// alignment, scheduler cadence and separately reported interruptions.
    public record Receipt(int span,boolean loaded,int joules,long elapsed,long motion,long unpowered,
                          long interlocked,long switchedOff) {
        private static final Receipt EMPTY=new Receipt(0,false,0,0,0,0,0,0);
        private static final String[] KEYS={"height","loaded","joules","elapsed","motion","no_power","blocked","disabled"};
        void save(ValueOutput out){
            var a=new long[]{span,loaded?1:0,joules,elapsed,motion,unpowered,interlocked,switchedOff};
            for(int i=0;i<KEYS.length;i++)out.putLong(KEYS[i],a[i]);
        }
        static Receipt load(ValueInput in){
            var a=new long[KEYS.length];
            for(int i=0;i<KEYS.length;i++)a[i]=in.getLongOr(KEYS[i],0);
            if(a[0]<=0||a[0]>MAX_SPAN||a[2]<0||a[2]>quoteJ((int)a[0],a[1]!=0)||a[3]<0)return EMPTY;
            return new Receipt((int)a[0],a[1]!=0,(int)a[2],a[3],Math.clamp(a[4],0,a[3]),
                    Math.clamp(a[5],0,a[3]),Math.clamp(a[6],0,a[3]),Math.clamp(a[7],0,a[3]));
        }
    }
    private BlockPos from,to;
    private boolean loaded;
    private int paid, credit, hold;
    private long departure=-1,nextWork,alignedAt=-1,lastPaid=-1,freezeAt=-1,holdSince=-1,spent;
    private final long[] holdTicks=new long[SUPPLY_CUT+1];
    private Receipt previousReceipt=Receipt.EMPTY;
    private Phase phase=Phase.PARKED;

    public boolean moving(){return from!=null&&to!=null&&!from.equals(to);}
    public @Nullable BlockPos origin(){return from;}
    public @Nullable BlockPos destination(){return to;}
    public long departedAt(){return departure;}
    public int journeyJ(){return moving()?paid*STEP_J+credit:previousReceipt.joules;}
    public long totalJ(){return spent;}
    public boolean carrying(){return loaded;}
    public Phase phase(){return phase;}

    public static int steps(int rise,boolean loaded) {
        var distance=Math.abs((long)rise);
        return distance>0&&distance<=MAX_SPAN?(int)distance*(loaded?3:2)+2:0;
    }
    public static int quoteJ(int rise,boolean loaded){return STEP_J*steps(rise,loaded);}
    public static int nominalTicks(int rise,boolean loaded){
        var n=steps(rise,loaded);
        return n==0?0:GRIP_TICKS+n*WINDOW+ALIGN_TICKS;
    }

    /// Use only for a freshly installed empty carriage, not to replace a
    /// loaded, stranded carriage or change an in-progress route.
    public boolean park(BlockPos station){
        if(from!=null)return false;
        from=to=station.immutable();phase=Phase.PARKED;
        return true;
    }

    public boolean begin(long now,BlockPos a,BlockPos b,boolean loaded){
        if(moving()||from!=null&&!from.equals(a)||a.getX()!=b.getX()||a.getZ()!=b.getZ()
                ||steps(b.getY()-a.getY(),loaded)==0)return false;
        from=a.immutable();to=b.immutable();this.loaded=loaded;
        paid=credit=hold=0;departure=now;nextWork=now+GRIP_TICKS;alignedAt=lastPaid=freezeAt=holdSince=-1;
        java.util.Arrays.fill(holdTicks,0);
        phase=Phase.GRIPPING;
        return true;
    }

    public Phase advance(ServerLevel level,BlockPos drive,Direction towardSource,boolean clear,boolean enabled){
        return advance(level.getGameTime(),clear,enabled,joules->
            joules==STEP_J&&MechanicalPressBlock.gearFeed(level,drive,towardSource,1,MechanicalPressBlock.DriveIntent.RUN)
                        ==MechanicalPressBlock.Drive.CRANK_READY?STEP_J:0);
    }

    /// This overload is also used by a cupboard that actually budgets a
    /// real electrical amount through the established grid in lieu of
    /// mechanical input. The callback returns only what was paid. Keep a
    /// partial payment as non-motion credit, even through reload or outage.
    public Phase advance(long now,boolean clear,boolean enabled,IntUnaryOperator work){
        return advance(now,clear,enabled,true,work);
    }

    /// Removing a physical shaft or live service is power loss, not an
    /// operator stop. The same brake applies, but the journey report says why.
    public Phase advance(long now,boolean clear,boolean enabled,boolean supplied,IntUnaryOperator work){
        if(!moving())return phase=Phase.PARKED;
        int total=steps(to.getY()-from.getY(),loaded);
        if(!enabled||!clear||!supplied){
            if(!reached(now)){
                // Stop even the visible fraction of an already paid stroke.
                // Its unspent movement remains available after restart.
                if(freezeAt<0&&lastPaid>=0&&now>=lastPaid&&now<lastPaid+WINDOW)freezeAt=now;
                waitFor(!enabled?CONTROL_WAIT:!clear?PHYSICAL_WAIT:SUPPLY_CUT,now);
                return phase=!enabled?Phase.SWITCHED_OFF:!clear?Phase.OBSTRUCTED:Phase.STARVED;
            }
            return phase=Phase.LANDED;
        }
        if(hold==PHYSICAL_WAIT||hold==CONTROL_WAIT||hold==SUPPLY_CUT)waitFor(NO_WAIT,now);
        if(freezeAt>=0){
            long rest=Math.max(0,now-freezeAt);
            lastPaid+=rest;nextWork+=rest;
            if(alignedAt>=0)alignedAt+=rest;
            freezeAt=-1;
            phase=paid==total?Phase.BRAKING:Phase.RUNNING;
        }
        if(paid>=total){
            if(now<lastPaid+WINDOW)return phase=Phase.BRAKING;
            return phase=now<alignedAt?Phase.ALIGNING:Phase.LANDED;
        }
        if(now<nextWork)return phase=paid==0?Phase.GRIPPING:phase;
        // Guard the half-second mechanical allocation even if the same
        // controller is revisited by scheduled and neighbour ticks.
        nextWork=now+WINDOW;
        int received=Math.clamp(work.applyAsInt(STEP_J-credit),0,STEP_J-credit);
        spent=spent>Long.MAX_VALUE-received?Long.MAX_VALUE:spent+received;
        credit+=received;
        if(credit<STEP_J){waitFor(POWER_WAIT,now);return phase=Phase.STARVED;}
        waitFor(NO_WAIT,now);
        paid++;credit=0;
        lastPaid=now;
        if(paid==total){
            alignedAt=now+WINDOW+ALIGN_TICKS;
            return phase=Phase.BRAKING;
        }
        return phase=Phase.RUNNING;
    }

    public boolean reached(long now){
        return moving()&&freezeAt<0&&alignedAt>=0&&now>=alignedAt;
    }
    public long elapsed(long now){
        return !moving()?previousReceipt.elapsed:departure<0?0:Math.max(0,(reached(now)?alignedAt:now)-departure);
    }

    public Receipt receipt(long now){
        if(!moving())return previousReceipt;
        long motion=paid<=0?0:(long)(paid-1)*WINDOW+Math.clamp((freezeAt<0?now:freezeAt)-lastPaid,0,WINDOW);
        long end=reached(now)?alignedAt:now;
        return new Receipt(Math.abs(to.getY()-from.getY()),loaded,journeyJ(),elapsed(now),motion,
                sumHold(POWER_WAIT,end)+sumHold(SUPPLY_CUT,end),sumHold(PHYSICAL_WAIT,end),sumHold(CONTROL_WAIT,end));
    }
    private long sumHold(int kind,long now){
        return holdTicks[kind]+(hold==kind&&holdSince>=0?Math.max(0,now-holdSince):0);
    }
    private void waitFor(int kind,long now){
        if(kind==hold)return;
        if(hold!=NO_WAIT)holdTicks[hold]=sumHold(hold,now);
        hold=kind;holdSince=kind==NO_WAIT?-1:now;
    }

    /// Only the owner calls this, after it has really handed off the load or
    /// confirmed the empty return. A blocked receiver leaves both accounts
    /// at the same dock indefinitely, without paying extra energy.
    public boolean docked(long now){
        if(!reached(now))return false;
        previousReceipt=receipt(now);
        from=to;loaded=false;phase=Phase.PARKED;
        return true;
    }

    /// Physical endpoint of the next requested tooth. The caller can check
    /// the real deck sweep before charging, even across a voxel boundary.
    double nextY(){
        if(!moving())return from==null?0:from.getY();
        int rise=to.getY()-from.getY();
        int total=steps(rise,loaded);
        return height(from.getY(),rise,total,Math.min(total,paid+1));
    }

    public Pose pose(){
        if(from==null)return new Pose(0,0,lastPaid,0,phase,false);
        int rise=to.getY()-from.getY();
        if(rise==0)return new Pose(from.getY(),from.getY(),lastPaid,0,phase,loaded);
        int total=steps(rise,loaded);
        var last=new Pose(height(from.getY(),rise,total,Math.max(0,paid-1)),
                height(from.getY(),rise,total,paid),lastPaid,Math.abs(rise),phase,loaded);
        if(freezeAt<0)return last;
        var held=last.y(freezeAt);
        return new Pose(held,held,freezeAt,last.span(),last.phase(),last.loaded());
    }
    private static double height(int from,int rise,int total,int paid){
        if(paid<=0)return from;
        if(paid>=total)return from+rise;
        // The first and final powered movements are half-length. Their
        // smaller travel gives the drum a readable start and dock approach.
        return from+rise*(paid-.5)/(total-1);
    }

    public void save(ValueOutput out){
        if(from!=null){out.putLong("from",from.asLong());out.putLong("to",to.asLong());}
        out.putBoolean("load",loaded);out.putInt("travel",paid);out.putInt("credit",credit);
        out.putLong("departed",departure);out.putLong("next_work",nextWork);
        out.putLong("last_paid",lastPaid);out.putLong("freeze",freezeAt);out.putLong("aligned",alignedAt);out.putLong("work_j",spent);
        out.putInt("phase",phase.ordinal());
        if(previousReceipt.span>0)previousReceipt.save(out.child("settled_receipt"));
        for(int i=1;i<holdTicks.length;i++)out.putLong("hold_ticks_"+i,holdTicks[i]);
        out.putInt("held_by",hold);out.putLong("hold_since",holdSince);
    }
    public void load(ValueInput in){
        from=in.getLong("from").map(BlockPos::of).orElse(null);
        to=in.getLong("to").map(BlockPos::of).orElse(from);
        if(from!=null&&(from.getX()!=to.getX()||from.getZ()!=to.getZ()))to=from;
        loaded=moving()&&in.getBooleanOr("load",false);
        int total=moving()?steps(to.getY()-from.getY(),loaded):0;
        if(total==0){to=from;loaded=false;}
        paid=Math.clamp(in.getIntOr("travel",0),0,total);
        credit=paid<total?Math.clamp(in.getIntOr("credit",0),0,STEP_J-1):0;
        departure=in.getLongOr("departed",-1);
        nextWork=in.getLongOr("next_work",0);lastPaid=in.getLongOr("last_paid",-1);
        alignedAt=paid>0&&paid==total?in.getLongOr("aligned",lastPaid+WINDOW+ALIGN_TICKS):-1;
        freezeAt=lastPaid<0||paid==0?-1:in.getLongOr("freeze",-1);
        if(freezeAt>=0&&(freezeAt<lastPaid||freezeAt>=lastPaid+WINDOW))freezeAt=-1;
        previousReceipt=in.child("settled_receipt").map(Receipt::load).orElse(Receipt.EMPTY);
        java.util.Arrays.fill(holdTicks,0);
        if(moving())for(int i=1;i<holdTicks.length;i++)holdTicks[i]=Math.max(0,in.getLongOr("hold_ticks_"+i,0));
        hold=moving()?Math.clamp(in.getIntOr("held_by",0),0,SUPPLY_CUT):NO_WAIT;
        holdSince=hold==NO_WAIT?-1:in.getLongOr("hold_since",-1);
        spent=Math.max(0,in.getLongOr("work_j",0));
        int index=in.getIntOr("phase",0);
        phase=!moving()||index<0||index>=Phase.values().length?Phase.PARKED:Phase.values()[index];
    }
}
