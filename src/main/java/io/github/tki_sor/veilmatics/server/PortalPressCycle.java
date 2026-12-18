package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// A portal has one moving crosshead. Its occupied dies share a single
/// normalized journey, but each still owns and later settles its own stock.
/// The power source and clearance are live answers, not stored assumptions.
public final class PortalPressCycle {
    public static final int WINDOW=PowerWindow.TICKS;
    public static final double CONTACT=PortalPressMotion.CONTACT;
    public enum Phase { PARKED, ARMED, MOVING, STARVED, STOPPED, OBSTRUCTED, CHANGED, SAFE_TOP, OFFLINE, RETREATING }

    public record Die(BlockPos position,PressDieWork job,int joules){
        public Die{position=position.immutable();}
    }
    public record Pose(long token,int total,int workBefore,int workAfter,int elapsed,long measuredAt,Phase phase,
                       double retreatFrom){
        public Pose(long token,int total,int workBefore,int workAfter,int elapsed,long measuredAt,Phase phase){
            this(token,total,workBefore,workAfter,elapsed,measuredAt,phase,-1);
        }
        public boolean retreating(){return retreatFrom>=0;}
        public double progress(double tick){
            if(total==0)return 0;
            double travel=elapsed+(phase==Phase.MOVING||phase==Phase.RETREATING?Math.max(0,tick-measuredAt):0);
            double step=Math.clamp(travel/WINDOW,0,1);
            if(retreating())return retreatPose(retreatFrom,step);
            // All forming work is paid at bottom. The same physical drive
            // then carries the closed crank back to top, without a new bill.
            if(workBefore==total)return CONTACT+(1-CONTACT)*step;
            return CONTACT*(workBefore+(workAfter-workBefore)*step)/total;
        }
        public double displacement(double tick,int span){return PortalPressMotion.displacement(span,progress(tick));}
    }
    @FunctionalInterface public interface Guard { boolean clear(double fromCycle,double toCycle); }
    public interface Drive {
        /// Physically connected even if no fresh budget remains.
        boolean connected();
        /// True only after a whole requested interval has been paid.
        boolean buy(long cohort,int joules);
    }

    private List<Die> dies=List.of();
    private long token,last=Long.MIN_VALUE,nextPurchase=Long.MIN_VALUE;
    private int span,total,from,to,elapsed=WINDOW;
    private Phase phase=Phase.PARKED;
    private double retreatFrom=-1;

    public List<Die> dies(){return dies;}
    public long token(){return token;}
    public int paid(){return to;}
    public int total(){return total;}
    public boolean active(){return token>0;}
    public boolean safeTop(){return phase==Phase.SAFE_TOP;}
    public boolean reachedBottom(){return active()&&from==total;}
    public boolean slicePending(){return elapsed<WINDOW;}
    public Phase phase(){return phase;}
    public Pose pose(){return new Pose(token,total,from,to,elapsed,last,phase,retreatFrom);}
    boolean retreating(){return retreatFrom>=0;}

    /// A genuinely removed die can turn a paid stroke into recovery.
    /// The pose is sampled at its last authorized tick, never extrapolated.
    boolean beginRetreat(long now){
        if(!active()||safeTop()||retreating())return false;
        retreatFrom=pose().progress(last);
        elapsed=0;last=now;phase=Phase.ARMED;
        return true;
    }

    private static double retreatPose(double start,double normalized){
        // Before the dead center, reverse along the paid descent only.
        // After forming, continue the original opening direction.
        return start<CONTACT?start*(1-normalized):start+(1-start)*normalized;
    }

    public boolean begin(long next,List<Die> pupils){
        if(pupils.isEmpty())return false;
        var first=pupils.getFirst();
        return begin(next,2+(first.joules()-first.job().workJ(2))/600,pupils);
    }
    public boolean begin(long next,int fit,List<Die> pupils){
        if(active()||next<=0||!valid(fit,pupils))return false;
        dies=List.copyOf(pupils);token=next;span=fit;total=dies.stream().mapToInt(Die::joules).sum();
        from=to=0;elapsed=WINDOW;retreatFrom=-1;
        nextPurchase=last=Long.MIN_VALUE;phase=Phase.ARMED;return true;
    }
    private static boolean valid(int span,List<Die> dies){
        if(span<2||span>PressHallPlan.MAX_STROKE||dies.isEmpty()||dies.size()>PortalPressPlan.MAX_DIES)return false;
        var used=new HashSet<BlockPos>();
        for(var die:dies){
            if(!die.job().fits(span)||die.joules()!=die.job().workJ(span)||!used.add(die.position()))return false;
        }
        return true;
    }

    public boolean retire(){
        if(!safeTop())return false;
        reset();return true;
    }

    /// A failed reservation has not moved the slide, and there is nothing to
    /// refund. Already paid work or an already engaged workpiece is not reset.
    public boolean withdrawUnstarted(int paidCredit){
        if(!active()||to!=0||slicePending()||retreating()||paidCredit!=0)return false;
        reset();return true;
    }

    private void reset(){
        dies=List.of();token=0;span=total=from=to=0;elapsed=WINDOW;
        phase=Phase.PARKED;retreatFrom=-1;nextPurchase=last=Long.MIN_VALUE;
    }

    /// Suspend a bought stroke without discarding any elapsed work or
    /// touching the source. A fully reached return still remains settled.
    boolean holdOffline(long now){return hold(now,Phase.OFFLINE);}

    /// A real structure edit can occur synchronously after movement sampled
    /// this same game tick. Deduplication protects travel, not the stop.
    boolean holdChanged(long now){return hold(now,Phase.CHANGED);}

    private boolean hold(long now,Phase why){
        if(!active()||safeTop()||phase==why)return false;
        phase=why;last=now;return true;
    }

    public void tick(long now,boolean sameFurniture,boolean enabled,Guard sweep,Drive drive){
        if(!active()||safeTop()||now==last)return;
        last=now;
        if(!sameFurniture){phase=Phase.CHANGED;return;}
        if(!enabled){phase=Phase.STOPPED;return;}

        if(retreating()){
            if(!drive.connected()){phase=Phase.STARVED;return;}
            double start=retreatPose(retreatFrom,elapsed/(double)WINDOW);
            double end=retreatPose(retreatFrom,(elapsed+1d)/WINDOW);
            if(!clearPaidSlice(sweep,start,end)){phase=Phase.OBSTRUCTED;return;}
            elapsed++;
            phase=elapsed>=WINDOW?Phase.SAFE_TOP:Phase.RETREATING;
            return;
        }
        if(slicePending()){
            if(!drive.connected()){phase=Phase.STARVED;return;}
            if(!stepClear(sweep,from,to,elapsed)){phase=Phase.OBSTRUCTED;return;}
            elapsed++;
            if(slicePending()){phase=Phase.MOVING;return;}
            if(from==total){phase=Phase.SAFE_TOP;return;}
            if(to==total){
                // This transition is exactly at the crank's lower dead point.
                // Return travel remains subject to real clearance and power.
                from=total;elapsed=0;phase=Phase.MOVING;return;
            }
        }

        if(now<nextPurchase){
            phase=Phase.ARMED;return;
        }
        int request=Math.min(total-to,PressHallController.BAY_J_PER_WINDOW*dies.size());
        if(!stepClear(sweep,to,to+request,0)){
            phase=Phase.OBSTRUCTED;return;
        }
        nextPurchase=now+WINDOW;
        if(!drive.buy(token,request)){phase=Phase.STARVED;return;}
        from=to;to+=request;elapsed=0;phase=Phase.MOVING;
    }

    private boolean stepClear(Guard test,int before,int after,int tick){
        double start=before==total?CONTACT+(1-CONTACT)*tick/WINDOW:
            CONTACT*(before+(after-before)*tick/(double)WINDOW)/total;
        double end=before==total?CONTACT+(1-CONTACT)*(tick+1)/WINDOW:
            CONTACT*(before+(after-before)*(tick+1)/(double)WINDOW)/total;
        return clearPaidSlice(test,start,end);
    }

    /// A step spanning the dead center covers its full physical extremum,
    /// even if neither sampled endpoint is fully down.
    static boolean clearPaidSlice(Guard test,double start,double end){
        if(start<CONTACT&&end>CONTACT)return test.clear(start,CONTACT)&&test.clear(CONTACT,end);
        return test.clear(start,end);
    }

    void save(ValueOutput out){
        if(!active())return;
        int[] inventory=new int[dies.size()*4];int offset=0;
        for(var work:dies){
            long position=work.position().asLong();
            inventory[offset++]=(int)(position>>>32);inventory[offset++]=(int)position;
            inventory[offset++]=work.job().ordinal();inventory[offset++]=work.joules();
        }
        out.putIntArray("press_cohort_dies",inventory);
        out.putLong("press_cohort",token);out.putLong("press_purchase_at",nextPurchase);
        out.putInt("press_crank_span",span);
        out.putInt("press_paid_before",from);out.putInt("press_paid_after",to);out.putInt("press_ticks",elapsed);
        out.putInt("press_common_phase",phase.ordinal());
        if(retreating())out.putDouble("press_recover_from",retreatFrom);
    }

    static PortalPressCycle load(ValueInput in){
        var cycle=new PortalPressCycle();
        var data=in.getIntArray("press_cohort_dies").orElseGet(()->new int[0]);
        if(data.length<4||data.length%4!=0||data.length>4*PortalPressPlan.MAX_DIES)return cycle;
        var list=new ArrayList<Die>();
        for(int i=0;i<data.length;i+=4){
            if(data[i+2]<0||data[i+2]>=PressDieWork.values().length||data[i+3]<1)return cycle;
            long position=(long)data[i]<<32|(data[i+1]&0xffffffffL);
            list.add(new Die(BlockPos.of(position),PressDieWork.saved(data[i+2]),data[i+3]));
        }
        if(!cycle.begin(in.getLongOr("press_cohort",0),in.getIntOr("press_crank_span",0),list))return cycle;
        cycle.to=Math.clamp(in.getIntOr("press_paid_after",0),0,cycle.total);
        cycle.from=Math.clamp(in.getIntOr("press_paid_before",cycle.to),0,cycle.to);
        double retreat=in.getDoubleOr("press_recover_from",-1);
        cycle.retreatFrom=Double.isFinite(retreat)&&retreat>=0&&retreat<=1?retreat:-1;
        cycle.elapsed=!cycle.retreating()&&cycle.from==cycle.to&&cycle.to<cycle.total?WINDOW:
            Math.clamp(in.getIntOr("press_ticks",WINDOW),0,WINDOW);
        cycle.nextPurchase=in.getLongOr("press_purchase_at",Long.MIN_VALUE);
        if((cycle.reachedBottom()||cycle.retreating())&&!cycle.slicePending())cycle.phase=Phase.SAFE_TOP;
        else {
            int marker=in.getIntOr("press_common_phase",Phase.ARMED.ordinal());
            var restored=Phase.values()[Math.clamp(marker,0,Phase.values().length-1)];
            cycle.phase=restored==Phase.MOVING||restored==Phase.RETREATING||restored==Phase.PARKED||
                restored==Phase.SAFE_TOP?Phase.ARMED:restored;
        }
        return cycle;
    }
}
