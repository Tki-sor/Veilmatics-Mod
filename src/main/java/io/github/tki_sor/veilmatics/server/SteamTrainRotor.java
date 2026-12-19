package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Expansion;
import io.github.tki_sor.veilmatics.simulation.SteamTrainCycle;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// Continuous rotation is driven by paid bus work and a real expansion pulse,
/// not a ticking animation or an energy credit per placed block.
public final class SteamTrainRotor extends EnergyBuffer {
    private VoxelPlant.@Nullable Snapshot structure;
    private SteamTrainLayout.@Nullable Plan plan;
    private boolean entering,dirty=true;
    private final SteamTrainCondenser condenser=new SteamTrainCondenser(this);
    private SteamTrainCondenser.Layout cooling=SteamTrainCondenser.NONE;
    SteamTrainCondenser condenser(){return condenser;}
    SteamTrainCondenser.Layout coolingLayout(){return cooling;}
    private long inletJ,outletJ,returnedMb,admissions,exhaustWork;
    private long runningAt=Long.MIN_VALUE,gateTick=Long.MIN_VALUE,workWindow=Long.MIN_VALUE;
    private int windowDrawn;
    // Two coupled inertial reservoirs, only for the rendered angle. They never expose electrical work.
    private static final double SHAFT_TAU=3.5;
    private float driving,rolling;
    private long valveOpened=Long.MIN_VALUE;
    private int[] geometry={};
    private @Nullable AABB bounds;

    SteamTrainRotor(BlockPos p,BlockState s){super(p,s);}
    static @Nullable SteamTrainRotor at(ServerLevel l,VoxelPlant.Snapshot s){
        var core=s.core();
        if (s.formed()&&core!=null&&TransportBlockEntity.present(l,core) instanceof SteamTrainRotor r) {
            if (r.structure!=s) r.bind(l,s);
            if (r.plan!=null) return r;
        }
        return null;
    }
    void bind(ServerLevel l,VoxelPlant.Snapshot s) {
        if (s==structure)return;
        structure=s;
        plan=s.formed()?SteamTrainLayout.read(s):null;
        cooling=plan==null?SteamTrainCondenser.NONE:SteamTrainCondenser.layout(s,plan);
        var now=plan==null?new int[0]:SteamTrainLayout.encode(plan,worldPosition,cooling);
        if(cooling.capacity()>0)condenser.wake(l);
        if (!Arrays.equals(geometry,now)) {
            geometry=now;bounds=null;dirty=true;sync(l);
        }
    }
    int watts(){return plan==null?0:plan.watts();}

    Component report(ServerLevel l){
        var active=plan;
        if (active==null) return Component.translatable(SteamTrainBlock.TEXT+"unformed");
        var in=active.inlet();
        var reason=SignalLanes.held(l,worldPosition)||SignalLanes.held(l,in.pos()) ?
                Component.translatable(SteamTrainBlock.TEXT+"isolation") : SteamMain.select(l,in.pos(),in.outside()).phase().label();
        var exhaust=active.exhaust();
        boolean ready=condenser.space(cooling)>0||exhaust!=null&&!SignalLanes.held(l,exhaust.pos())&&CondenserBody.collect(l,exhaust.pos(),exhaust.outside(),1,false)>0;
        var reason2=Component.translatable(SteamTrainBlock.TEXT+(active.stages().size()>1+active.fields().size()?"field_limit":active.stages().size()<1+active.fields().size()?"flow_limit":"load_limit"));
        return Component.translatable(SteamTrainBlock.TEXT+"read",active.stages().size(),active.watts(),joules(),returnedMb,reason,
                Component.translatable(SteamTrainBlock.TEXT+(ready?"low_backpressure":"venting"))).append(Component.literal(" · ")).append(reason2);
    }

    int draw(ServerLevel l,int request,boolean exact,boolean commit) {
        var work=plan;
        if (work==null||entering||request<=0||SignalLanes.held(l,worldPosition)) return 0;
        long now=l.getGameTime(),slot=now/io.github.tki_sor.veilmatics.simulation.PowerWindow.TICKS;
        int room=work.watts()/2-(slot==workWindow?windowDrawn:0);
        if(room<=0||exact&&request>room)return 0;
        request=Math.min(request,room);
        int carry=Math.clamp(joules(),0,Expansion.EXPANDED_J*2);
        var inlet=work.inlet();var outlet=work.exhaust();
        int converted=0,returned=0;
        SteamMain.Feed pipe=null;
        SteamMain.Admission possible=SteamMain.Admission.NONE;
        if (carry<request&&PowerCableBlock.activePosition(l,inlet.pos())&&!SignalLanes.held(l,inlet.pos())) {
            pipe=SteamMain.select(l,inlet.pos(),inlet.outside());
            possible=pipe.stroke(l,false);
            int wet=potentialWet(l,outlet,possible);
            converted=SteamTrainCycle.expand(work.blades(),work.stators(),possible.joules,wet).electricityJ();
        }
        if (exact&&carry+converted<request) return 0;
        if (!commit) return Math.min(request,carry+converted);
        entering=true;
        try {
            if (pipe!=null&&possible!=SteamMain.Admission.NONE) {
                var actual=pipe.stroke(l,true);
                if(actual==SteamMain.Admission.WET){
                    returned=condenser.accept(l,cooling,Expansion.FEED_MB);
                    if(returned<Expansion.FEED_MB&&outlet!=null&&!SignalLanes.held(l,outlet.pos()))
                        returned+=CondenserBody.collect(l,outlet.pos(),outlet.outside(),Expansion.FEED_MB-returned,true);
                }
                var admission=SteamTrainCycle.expand(work.blades(),work.stators(),actual.joules,returned);
                converted=admission.electricityJ();
                // Only a new, paid hot admission has recoverable work; stored electricity cannot feed this tap.
                if(actual.joules==Expansion.EXPANDED_J&&outlet!=null&&!SignalLanes.held(l,outlet.pos())){
                    int recovered=ExhaustTurbineBlock.acceptTrain(l,outlet,admission.exhaustJ());
                    exhaustWork=saturated(exhaustWork,recovered);
                }
                if (actual!=SteamMain.Admission.NONE&&!isRemoved()) {
                    if(gateTick==Long.MIN_VALUE||now-gateTick>=13)valveOpened=now;
                    gateTick=now;
                    inletJ=saturated(inletJ,actual.joules);
                    admissions=saturated(admissions,1);returnedMb=saturated(returnedMb,returned);
                    SteamMain.show(l,inlet.pos(),pipe.path(),l.getGameTime());
                }
            }
            if (isRemoved()||TransportBlockEntity.present(l,worldPosition)!=this) return 0;
            // A synchronous neighbor callback can replace an outlet or close a
            // shaft during fuel admission. Keep that real paid stroke once,
            // but don't deliver through a machine no longer validated.
            int available=carry+converted;
            if (plan!=work || exact&&available<request) {
                store(available);
                return 0;
            }
            int delivery=Math.min(request,available);
            store(available-delivery);
            if (delivery!=0) {
                if(slot!=workWindow){workWindow=slot;windowDrawn=0;}
                windowDrawn+=delivery;
                outletJ=saturated(outletJ,delivery);
                var tick=l.getGameTime();
                double t=elapsed(tick,0),fade=decay(t);
                // Filter delivered work over the recent bus interval.  Two
                // loads can draw at opposite ends of a metering window: the
                // needle must not fall to zero just because the counter reset.
                double interval=runningAt==Long.MIN_VALUE?1000:Math.max(0,tick-runningAt);
                dialPrevious=(float)dial(interval);
                dialImpulse=(float)(dialImpulse*Math.exp(-interval/DIAL_PERIOD)+delivery/(Math.max(1,work.watts()/20.)*DIAL_PERIOD));
                rolling=(float)((rolling+driving*t)*fade);
                driving=(float)(driving*fade+delivery);
                runningAt=tick;sync(l);
            }
            return delivery;
        } finally { entering=false; }
    }
    private int potentialWet(ServerLevel l,SteamTrainLayout.@Nullable Terminal outlet,SteamMain.Admission offer) {
        if(offer!=SteamMain.Admission.WET)return 0;
        int inside=Math.min(Expansion.FEED_MB,condenser.space(cooling));
        return inside+(outlet!=null&&!SignalLanes.held(l,outlet.pos())
            ?CondenserBody.collect(l,outlet.pos(),outlet.outside(),Expansion.FEED_MB-inside,false):0);
    }
    private static final double DIAL_PERIOD=10.0;
    private float dialPrevious,dialImpulse;
    private double dial(double age){
        double slow=Math.exp(-age/DIAL_PERIOD),fast=Math.exp(-age/1.8);
        return dialPrevious*fast+dialImpulse*(slow-fast)*(DIAL_PERIOD/(DIAL_PERIOD-1.8));
    }
    /// A lightly damped ammeter, not boiler pressure. One step of deflection
    /// is added for actually paid joules, including simultaneous consumers;
    /// between receipts it relaxes analytically with no additional packets.
    public float loadReading(long tick,float partial) {
        if(runningAt==Long.MIN_VALUE||tick<runningAt)return 0;
        double age=tick-runningAt+partial;
        if(age>70)return 0;
        return (float)Math.clamp(dial(age),0,1);
    }
    public long admittedJ(){return inletJ;}
    public long deliveredJ(){return outletJ;}
    public long exhaustWorkJ(){return exhaustWork;}
    public long recoveredMb(){return returnedMb;}
    public long strokes(){return admissions;}
    public int[] geometry(){return geometry;}
    public float lift(long tick,float partial){
        if(gateTick==Long.MIN_VALUE||tick<gateTick)return 0;
        double t=tick-gateTick+partial;
        double start=tick-Math.max(gateTick-13,valveOpened)+partial;
        return (float)(ease(Math.clamp(start/2,0,1))*ease(Math.clamp((13-t)/6,0,1)));
    }
    private static double ease(double u){return u*u*(3-2*u);}
    private double elapsed(long tick,float partial){
        return runningAt==Long.MIN_VALUE?16.0:Math.clamp((tick-runningAt+partial)/SHAFT_TAU,0,16);
    }
    private static double decay(double t){return t>=16?0:Math.exp(-t);}
    public double turns(long tick,float partial){
        double t=elapsed(tick,partial);
        // A fresh pulse starts with zero added speed. Consecutive loads preserve both phase and speed;
        // an open circuit decays smoothly to the final angle and can never supply electricity.
        double waiting=(rolling+driving*(1+t))*decay(t);
        return (Math.floorMod(outletJ,1_800_000L)-waiting)/1800.0;
    }
    public AABB extent(){
        if(bounds==null)bounds=SteamTrainLayout.extent(worldPosition,geometry);
        return bounds;
    }
    private static long saturated(long old,int step){return Math.min(Long.MAX_VALUE-step,old)+step;}
    private void sync(ServerLevel l){if(!isRemoved()){var s=getBlockState();l.sendBlockUpdated(worldPosition,s,s,Block.UPDATE_CLIENTS);}}
    @Override protected void saveAdditional(ValueOutput o){
        super.saveAdditional(o);o.putLong("shaft_window",workWindow);o.putInt("shaft_drawn",windowDrawn);o.putLong("bleed_work",exhaustWork);o.putLong("train_steam_j",inletJ);o.putLong("train_work_j",outletJ);
        o.putLong("train_strokes",admissions);o.putLong("train_returned_mb",returnedMb);condenser.save(o);
    }
    @Override protected void loadAdditional(ValueInput i){
        super.loadAdditional(i);workWindow=i.getLongOr("shaft_window",Long.MIN_VALUE);windowDrawn=Math.max(0,i.getIntOr("shaft_drawn",0));exhaustWork=Math.max(0,i.getLongOr("bleed_work",0));inletJ=Math.max(0,i.getLongOr("train_steam_j",0));
        outletJ=Math.max(0,i.getLongOr("train_work_j",0));
        admissions=Math.max(0,i.getLongOr("train_strokes",0));returnedMb=Math.max(0,i.getLongOr("train_returned_mb",0));condenser.load(i);read(i);
    }
    private void read(ValueInput i){
        outletJ=Math.max(0,i.getLongOr("train_work_j",outletJ));
        dialPrevious=Math.clamp(i.getFloatOr("train_dial_before",0),0,4);
        dialImpulse=Math.clamp(i.getFloatOr("train_dial_after",0),0,4);
        runningAt=i.getLongOr("train_running_at",Long.MIN_VALUE);
        gateTick=i.getLongOr("train_valve_tick",Long.MIN_VALUE);
        valveOpened=i.getLongOr("train_valve_opened",gateTick);
        driving=Math.clamp(i.getFloatOr("train_angular_drive",0),0,1_000_000);
        rolling=Math.clamp(i.getFloatOr("train_angular_roll",0),0,1_000_000);
        i.getIntArray("train_form").ifPresent(a->{if(a.length<=64+13*VoxelPlant.PART_LIMIT){geometry=a;bounds=null;}});
    }
    private CompoundTag tag(boolean shape){
        var n=new CompoundTag();n.putLong("train_valve_tick",gateTick);n.putLong("train_work_j",outletJ);n.putLong("train_running_at",runningAt);n.putLong("train_valve_opened",valveOpened);n.putFloat("train_angular_drive",driving);n.putFloat("train_angular_roll",rolling);
        n.putFloat("train_dial_before",dialPrevious);n.putFloat("train_dial_after",dialImpulse);
        if(shape)n.putIntArray("train_form",geometry);
        return n;
    }
    @Override public void handleUpdateTag(ValueInput i){read(i);}
    @Override public void onDataPacket(Connection c,ValueInput i){read(i);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider receiver){return tag(true);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){
        return ClientboundBlockEntityDataPacket.create(this,(e,receiver)->{boolean shape=dirty;dirty=false;return tag(shape);});
    }
}
