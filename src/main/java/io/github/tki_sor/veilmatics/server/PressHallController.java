package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.POWER;
import static io.github.tki_sor.veilmatics.server.PressBayEntity.Phase.*;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.CrankTravel;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import org.jspecify.annotations.Nullable;

/// The control cabinet allocates paid work, while each die owns its billet
/// and progress. A blocked station does not stall its neighbours.
public final class PressHallController extends VoxelPlantBlock implements net.minecraft.world.level.block.EntityBlock,PowerInlet{
    public static final int BAY_J_PER_WINDOW=1200;
    public static final net.minecraft.world.level.block.state.properties.EnumProperty<Direction> SOCKET=net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
    private static final VoxelShape CABINET=box(1,0,1,15,15.25,15);
    enum ArtMount implements net.minecraft.util.StringRepresentable {
        NONE(Direction.NORTH,0),
        NORTH_LEFT(Direction.NORTH,-1),NORTH_RIGHT(Direction.NORTH,1),
        EAST_LEFT(Direction.EAST,-1),EAST_RIGHT(Direction.EAST,1),
        SOUTH_LEFT(Direction.SOUTH,-1),SOUTH_RIGHT(Direction.SOUTH,1),
        WEST_LEFT(Direction.WEST,-1),WEST_RIGHT(Direction.WEST,1);
        final Direction front;
        final int side;
        ArtMount(Direction front,int side){this.front=front;this.side=side;}
        @Override public String getSerializedName(){return name().toLowerCase(java.util.Locale.ROOT);}
        static ArtMount fitted(Direction front,int side) {
            return side==0?NONE:ArtMount.valueOf(front.name()+(side<0?"_LEFT":"_RIGHT"));
        }
    }
    private static final EnumProperty<ArtMount> ART_MOUNT=EnumProperty.create("art_mount",ArtMount.class);
    private static final java.util.Map<ArtMount,VoxelShape> ART_CABINETS=artCabinets();

    private static java.util.Map<ArtMount,VoxelShape> artCabinets() {
        var profiles=new java.util.EnumMap<ArtMount,VoxelShape>(ArtMount.class);
        for(var mount:ArtMount.values()){
            var shape=CABINET;
            for(var piece:PortalPressArtProfile.cabinetMount(mount.side))
                shape=Shapes.or(shape,Shapes.create(piece.box().move(.5-mount.side,0,-.5)));
            profiles.put(mount,Shapes.rotateHorizontal(shape.optimize()).get(mount.front));
        }
        return java.util.Map.copyOf(profiles);
    }

    static BlockState artMount(BlockState state,ArtMount mount){return state.setValue(ART_MOUNT,mount);}
    private static final WeakHashMap<PressHallCabinet,Service> RUNS=new WeakHashMap<>();
    private record PortalBed(int span,BlockPos anchor){}
    private static final class Service {
        final VoxelPlant.Snapshot shape;
        final PressHallPlan plan;
        final PressTowerLiftPlan lifts;
        final PortalPressPlan portals;
        final java.util.Map<BlockPos,PortalBed> portalBeds;
        final PlantEnvelope.Plan occupied;
        PressBedDispatch routes;
        List<PressBedRoute.Die> portFaces=List.of();
        long portsAt=Long.MIN_VALUE;
        boolean routingItems,routingEnabled;
        int priority,lastJ,lastLive,lastShaft;
        long pressTick=Long.MIN_VALUE;
        Service(VoxelPlant.Snapshot s){
            shape=s;plan=PressHallPlan.read(s);lifts=PressTowerLiftPlan.read(s);portals=PortalPressPlan.read(s);
            var beds=new java.util.HashMap<BlockPos,PortalBed>();
            for(var bridge:portals.bridges())for(var station:bridge.stations())
                beds.put(station.die(),new PortalBed(bridge.span(),bridge.link()));
            portalBeds=java.util.Map.copyOf(beds);
            var spans=plan.bays().stream().flatMap(b->java.util.Arrays.stream(PressDieWork.values())
                .map(job->new PlantEnvelope.Span(workId(b,job),PlantEnvelope.Kind.MOTION,b.stroke(job)))).toList();
            occupied=PlantEnvelope.plan(s,spans);
        }
        void routePress(ServerLevel l,BlockPos at,BlockState state,PressHallCabinet cabinet){
            long now=l.getGameTime();
            if(routes==null||now>=portsAt){
                portsAt=now+PowerWindow.TICKS;
                var ports=new ArrayList<PressBedRoute.Die>();
                for(var portal:portals.bridges())for(var die:portal.stations()){
                    var cell=shape.parts().get(die.die());
                    if(cell==null)continue;
                    var wired=MachinePorts.resolve(l,die.die(),cell.state());
                    ports.add(new PressBedRoute.Die(die.die(),wired.side(MachinePorts.Role.FEED),wired.side(MachinePorts.Role.PRODUCT)));
                }
                if(routes==null||!portFaces.equals(ports)){
                    portFaces=List.copyOf(ports);routes=PressBedDispatch.compile(shape,portFaces);routes.skin(l,shape);
                }
            }
            var tracks=routes;
            var actualMaterial=new PressBedMaterial(tracks);
            routingEnabled=!l.hasNeighborSignal(at);
            var transferPass=tracks.advanceRails(l,routingEnabled,die->cabinet.clearMouth(l,portals,die),die->{
                var location=portalBeds.get(die);
                return location!=null&&TransportBlockEntity.available(l,die)
                    &&TransportBlockEntity.present(l,die) instanceof PressBayEntity bed&&bed.job().fits(location.span());
            },die->{
                var location=portalBeds.get(die);
                var run=location==null?null:cabinet.portal(location.anchor());
                return (run==null||!run.holdingDamagedStroke())
                    &&TransportBlockEntity.present(l,die) instanceof PressBayEntity bed&&actualMaterial.canAdmit(l,shape,bed);
            });
            var inlet=MachinePorts.resolve(l,at,state).side(POWER);
            var control=shape.parts().get(at);
            var grid=control!=null&&control.exposed(inlet)?new PressCrossbarDrive.Grid(at,inlet):null;
            cabinet.pressPortals(l,shape,portals,grid,actualMaterial);
            // The die can start a paid 8-tick handoff during pressPortals.
            // Taking the earlier answer put that moving seat on the idle
            // 10-tick cadence, causing its already-transmitted trip to restart.
            routingItems=transferPass.needsNextTick(l);
        }
    }

    private record Claim(PressHallPlan.Bay plan,PressBayEntity bed,int request,int teeth){}
    public PressHallController(Properties p){
        super(p,PressHallPlan.FAMILY,"press_controller",true);
        registerDefaultState(defaultBlockState().setValue(SOCKET,Direction.WEST).setValue(ART_MOUNT,ArtMount.NONE));
    }
    @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<net.minecraft.world.level.block.Block,BlockState> b){super.createBlockStateDefinition(b);b.add(SOCKET,ART_MOUNT);}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){
        return super.shapeChanged(artMount(a.setValue(SOCKET,Direction.WEST),ArtMount.NONE),
            artMount(b.setValue(SOCKET,Direction.WEST),ArtMount.NONE));
    }
    @Override protected BlockState planState(BlockState state){return super.planState(artMount(state,ArtMount.NONE));}
    @Override protected BlockState rotate(BlockState st,net.minecraft.world.level.block.Rotation r){return super.rotate(st,r).setValue(SOCKET,r.rotate(st.getValue(SOCKET)));}
    @Override protected BlockState mirror(BlockState st,net.minecraft.world.level.block.Mirror m){return super.mirror(st,m).setValue(SOCKET,m.mirror(st.getValue(SOCKET)));}
    @Override public PressHallCabinet newBlockEntity(BlockPos p,BlockState s){return new PressHallCabinet(p,s);}
    private static @Nullable PressHallCabinet cabinet(ServerLevel l,BlockPos p){
        return TransportBlockEntity.present(l,p) instanceof PressHallCabinet box?box:null;
    }
    /// Use the current service's observed terminal rejection, not a fresh
    /// plant survey or a trial transfer. A port edit invalidates the old route.
    static @Nullable BlockPos lastRejectedOutlet(ServerLevel level,BlockPos at,Direction facing){
        var shape=VoxelPlant.cached(level,at);
        if(shape==null||!shape.formed()||shape.core()==null||!TransportBlockEntity.available(level,at))return null;
        var core=cabinet(level,shape.core());
        var live=core==null?null:RUNS.get(core);
        if(live==null||live.shape!=shape||!live.routingEnabled||live.routes==null
                ||live.portsAt==Long.MIN_VALUE||!TransportBlockEntity.available(level,shape.core()))return null;
        var outside=live.routes.rejectedOutlet(at,facing);
        return outside!=null&&TransportBlockEntity.available(level,outside)?outside:null;
    }

    /// A real player port edit is a topology change for the installed feed
    /// and output seats, even though the die's physical BlockState is unchanged.
    static void portalPortsChanged(ServerLevel level,BlockPos die){
        var shape=VoxelPlant.read(level,die);
        var at=shape.core();
        if(!shape.formed()||at==null||!(TransportBlockEntity.present(level,at) instanceof PressHallCabinet box))return;
        var service=RUNS.get(box);
        if(service!=null)service.portsAt=Long.MIN_VALUE;
        var body=PowerCableBlock.loaded(level,at);
        if(body!=null&&body.getBlock() instanceof PressHallController)
            level.scheduleTick(at,body.getBlock(),1);
    }
    @Override public boolean acceptsPower(BlockState state,Direction side){return !VoxelPlantBlock.joined(state,side);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
        return s.getValue(FORMED)?ART_CABINETS.get(s.getValue(ART_MOUNT)):CABINET;
    }
    @Override protected @Nullable LayoutPort layoutPort(ServerLevel l,BlockPos p,BlockState s){
        return new LayoutPort(MachinePorts.resolve(l,p,s).side(POWER),Component.translatable("status.veilmatics.press_hall.power"));
    }
    @Override protected boolean accepts(VoxelPlant.Snapshot s){
        var portal=PortalPressPlan.read(s);
        if(!portal.bridges().isEmpty())return true;
        return PressHallPlan.read(s).bays().stream().anyMatch(b->!portal.reservedDies().contains(b.die()));
    }
    @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){
        if(s.phase()!=VoxelPlant.Phase.INCOMPLETE)return null;
        var faults=PortalPressPlan.read(s).issues();
        return faults.isEmpty()?Component.translatable("status.veilmatics.press_hall.form"):faults.getFirst().message();
    }
    @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){
        var box=cabinet(l,p);
        if(box!=null){
            box.rebuild(l,s);
            if(!s.formed()){withdraw(l,p,RUNS.remove(box),null);box.retractLifts(l);box.retractPortals(l);}
        }
        if(s.formed())l.scheduleTick(p,this,1);
    }
    @Override protected void tick(BlockState st,ServerLevel l,BlockPos p,RandomSource r){
        super.tick(st,l,p,r);
        var s=VoxelPlant.read(l,p);var core=cabinet(l,p);
        if(!s.formed()||!p.equals(s.core())||core==null)return;
        var existing=RUNS.get(core);var live=existing!=null&&existing.shape==s?existing:new Service(s);
        if(live!=existing){
            RUNS.put(core,live);withdraw(l,p,existing,live);live.lifts.skin(l,s);
            PortalPressLink.skin(l,s,live.portals);core.rebuild(l,s);
        }
        long now=l.getGameTime();
        if(now>=live.pressTick){live.pressTick=now+PowerWindow.TICKS;service(l,p,st,live);}
        if(!live.portals.bridges().isEmpty()||core.hasPortals())live.routePress(l,p,st,core);
        if(!live.lifts.flights().isEmpty()||core.hasLifts())core.deliveries(l,live.lifts,!l.hasNeighborSignal(p));
        if(!core.isRemoved()&&l.getBlockState(p).is(this))
            l.scheduleTick(p,this,core.activeLift()||core.activePortal()||live.routingItems?1:PowerWindow.TICKS);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState st){
        var s=VoxelPlant.read(l,p);
        var core=cabinet(l,p);
        if(!s.formed()){
            if(s.phase()==VoxelPlant.Phase.INCOMPLETE&&p.equals(s.core())&&core!=null){
                var repair=core.portalRepairReadout(l);if(repair!=null)return repair;
            }
            var hint=layoutHint(s);
            if(hint!=null)return hint;
            return s.phase()==VoxelPlant.Phase.OFFLINE?s.message():Component.translatable("status.veilmatics.press_hall.form");
        }
        var t=core==null?null:RUNS.get(core);
        var portals=t!=null&&t.shape==s?t.portals:PortalPressPlan.read(s);
        if(!portals.bridges().isEmpty())return portalReadout(l,core,portals);
        if(core!=null){
            var repair=core.portalRepairReadout(l);if(repair!=null)return repair;
        }
        if(!portals.issues().isEmpty())return portals.issues().getFirst().message();
        return t==null?Component.translatable("status.veilmatics.press_hall.cabinet",PressHallPlan.read(s).bays().size(),0,0)
                :t.lastShaft>0?Component.translatable("status.veilmatics.press_hall.sources",t.plan.bays().size(),t.lastLive,2*t.lastShaft,2*(t.lastJ-t.lastShaft))
                :Component.translatable("status.veilmatics.press_hall.cabinet",t.plan.bays().size(),t.lastLive,2*t.lastJ);
    }
    /// The independent ram ledger above does not bill or meter a portal.
    /// Report fitted tools and enrolled billets from its real controller
    /// instead of displaying the old ledger's zero or dividing total J by a
    /// clock to invent live power. Point to the most urgent real stroke.
    private static Component portalReadout(ServerLevel level,@Nullable PressHallCabinet cabinet,PortalPressPlan plan){
        int installed=0,holding=0,best=-1;
        PortalPressRun focused=null;
        for(var bridge:plan.bridges()){
            installed+=bridge.stations().size();
            var run=cabinet==null?null:cabinet.portal(bridge.link());
            if(run==null)continue;
            holding+=run.enrolled().size();
            int rank=switch(run.pose().phase()){
                case OBSTRUCTED,CHANGED,OFFLINE,STARVED,STOPPED->3;
                case MOVING,RETREATING->2;
                case ARMED->1;
                case SAFE_TOP,PARKED->0;
            };
            if(rank>best){best=rank;focused=run;}
        }
        var key="status.veilmatics.portal_press.";
        var repair=cabinet==null?null:cabinet.portalRepairReadout(level);
        var detail=repair!=null?repair:focused==null?Component.translatable(key+"cabinet_wait"):focused.readout(level);
        return Component.translatable(key+"cabinet_live",installed,holding,detail);
    }
    private static void withdraw(ServerLevel l,BlockPos owner,@Nullable Service former,@Nullable Service next){
        if(former==null)return;
        var seats=new java.util.LinkedHashSet<BlockPos>(former.portalBeds.keySet());
        for(var bay:former.plan.bays())seats.add(bay.die());
        var independent=new java.util.HashSet<BlockPos>();
        if(next!=null)for(var bay:next.plan.bays())independent.add(bay.die());
        for(var p:seats){
            if(next!=null&&(next.portalBeds.containsKey(p)
                    ||independent.contains(p)&&!former.portalBeds.containsKey(p)))continue;
            if(!(TransportBlockEntity.present(l,p) instanceof PressBayEntity bed))continue;
            var other=VoxelPlant.read(l,p);
            if(other.formed()&&!owner.equals(other.core()))continue;
            // A dismantled local ram retracts its own built appearance.
            // Workpiece and paid cohort stay on the old real bed; the
            // authoritative run alone may release them at a safe top.
            bed.crosshead(false,0);bed.phase(OFFLINE);
        }
    }
    private static String workId(PressHallPlan.Bay b,PressDieWork tool){return "ram_"+b.die().asLong()+"_"+tool.ordinal();}
    private static void service(ServerLevel l,BlockPos p,BlockState st,Service s){
        var bays=s.plan.bays();if(bays.isEmpty())return;
        var claims=new ArrayList<Claim>();
        boolean stop=l.hasNeighborSignal(p);
        int n=bays.size(), first=s.priority; s.priority=(first+1)%n;
        for(int i=0;i<n;i++){
            var bay=bays.get((first+i)%n);var pos=bay.die();
            if(s.portals.reservedDies().contains(pos)||!(TransportBlockEntity.present(l,pos) instanceof PressBayEntity bed)
                ||bed.portalCohort()!=0)continue;
            bed.crosshead(false,bay.span());
            bed.drive(bay,0);
            // A bed's scheduled tick may follow this cabinet in the same
            // world tick. Settle the completed slice before reserving the
            // next one; advance is at most once per world tick.
            if(bed.motionPending())bed.advance(l);
            if(bed.finished()){
                if(!bed.deliver(l,s.shape,true))bed.phase(BLOCKED);
                continue;
            }
            if(bed.motionPending())continue;
            if(stop||l.hasNeighborSignal(pos)){bed.phase(STOPPED);continue;}
            var die=bed.job();
            if(!bed.matches(bay)){bed.phase(CHANGED);continue;}
            if(!die.fits(bay.span())){bed.phase(SHORT_STROKE);continue;}
            if(s.occupied.checkActive(l,workId(bay,die))!=null){bed.phase(OBSTRUCTION);continue;}
            if(!bed.deliver(l,s.shape,false)){bed.phase(BLOCKED);continue;}
            bed.load(l,s.shape);
            if(bed.stockKind()==0){bed.phase(IDLE);continue;}
            claims.add(new Claim(bay,bed,Math.min(BAY_J_PER_WINDOW,bed.job().workJ(bay.span())-bed.paid()),0));
        }
        s.lastLive=s.lastJ=s.lastShaft=0;if(claims.isEmpty())return;
        // Reserve mechanical work only when an actual local ram can take it.
        // Connected power makes up the remainder; never buy the same stroke twice.
        for(int i=0;i<claims.size();i++){
            var c=claims.get(i);var drive=c.plan.drive();if(drive==null)continue;
            int teeth=MechanicalPressBlock.shopTeeth(l,drive.port(),drive.shaftFace(),c.request/CrankTravel.TOOTH_J);
            if(teeth>0)claims.set(i,new Claim(c.plan,c.bed,c.request-teeth*CrankTravel.TOOTH_J,teeth));
        }
        var inlet=MachinePorts.resolve(l,p,st).side(POWER);
        var control=s.shape.parts().get(p);
        int offered=Math.min(PowerWindow.LINE_J,claims.stream().mapToInt(Claim::request).sum());
        int received=offered>0&&control!=null&&control.exposed(inlet)?PowerCableBlock.transfer(l,p,inlet,offered,offered,true):0;
        var doses=apportion(claims,received);
        for(int i=0;i<claims.size();i++){
            var c=claims.get(i);int shaftJ=c.teeth*CrankTravel.TOOTH_J;
            int dose=doses[i]+shaftJ;
            c.bed.drive(c.plan,c.teeth);
            if(dose<=0)c.bed.phase(STARVED);else {
                c.bed.pay(c.plan,p,doses[i]>0,shaftJ>0,dose);s.lastLive++;s.lastJ+=dose;s.lastShaft+=shaftJ;
            }
        }
    }
    private static int[] apportion(List<Claim> active,int fresh){
        int[] used=new int[active.size()];
        int cells=active.size();
        while(fresh>0&&cells>0){
            int portion=Math.max(1,fresh/cells);int next=0;
            for(int i=0;i<used.length&&fresh>0;i++){
                int rest=active.get(i).request-used[i];if(rest<=0)continue;
                int n=Math.min(Math.min(rest,portion),fresh);used[i]+=n;fresh-=n;
                if(n<rest)next++;
            }
            cells=next;
        }return used;
    }
}
