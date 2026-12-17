package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.MineCycle;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import org.jspecify.annotations.Nullable;

/// Shared winding house with independently sited shafts, vertical guide rails
/// and tipping floors. Each physical collar draws on the same finite seam as
/// neighbouring small mines; delivered ore, not sweep time, debits that seam.
public final class PitWorks extends VoxelPlantBlock implements ProcessBuffer.Host,PowerInlet {
    public static final String FAMILY="mine_headframe", DRIVE="winding_house", FOOT="collar", TRACK="guide", WHEEL="sheave", TIP="tippler";
    private static final Direction[] H={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
    private static final Map<ProcessBuffer,Layout> CACHE=new WeakHashMap<>();
    private record Shafts(VoxelPlant.Snapshot shape,List<Shaft> shafts,Set<BlockPos> outlets){}
    private static final Map<ProcessBuffer,Shafts> GEOMETRY=new WeakHashMap<>();
    static Shafts geometry(ServerLevel l,VoxelPlant.Snapshot s){
        var core=s.core()==null?null:ProcessBuffer.get(l,s.core(),false);var old=core==null?null:GEOMETRY.get(core);
        if(old!=null&&old.shape()==s)return old;var shafts=survey(s);var tips=new HashSet<BlockPos>();
        for(var shaft:shafts)tips.addAll(shaft.tips());
        var graph=new Shafts(s,shafts,Set.copyOf(tips));if(core!=null)GEOMETRY.put(core,graph);return graph;
    }
    static @Nullable Shaft coupled(ServerLevel l,VoxelPlant.Snapshot s,BlockPos seat){
        if(s.formed())for(var shaft:geometry(l,s).shafts())if(shaft.drives().contains(seat))return shaft;
        return null;
    }
    private static final VoxelShape ENGINE=Shapes.or(box(1,0,1,15,2,15),box(1,2,10,15,7,15),box(1,2,3,15,10,9));
    private static final VoxelShape COLLAR=Shapes.or(box(0,0,0,16,3,4),box(0,0,12,16,3,16),box(0,0,4,4,3,12),box(12,0,4,16,3,12),box(2,2,7,4,16,9),box(12,2,7,14,16,9));
    private static final VoxelShape GUIDE=Shapes.or(box(2,0,2,4,16,4),box(2,0,12,4,16,14),box(12,0,2,14,16,4),box(12,0,12,14,16,14),box(2,0,7,4,16,9),box(12,0,7,14,16,9));
    private static final VoxelShape SHEAVE=Shapes.or(box(1,0,2,15,2,14),box(2,2,5,4,11,11),box(12,2,5,14,11,11),box(5,4,3,11,13,13));
    private static final VoxelShape TIPPER=Shapes.or(box(1,0,1,15,3,15),box(1,2,9,15,9,14),box(3,3,1,13,7,10));
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return ENGINE;}
    public PitWorks(Properties p){super(p,FAMILY,DRIVE,true);}
    public static final class Collar extends VoxelPlantBlock implements ProcessBuffer.Host{
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return COLLAR;}
        public Collar(Properties p){super(p,FAMILY,FOOT,false);}
        @Override protected boolean observesPlant(){return true;}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){
            var b=ProcessBuffer.get(l,p,false);if(b==null)return;
            if(s.formed()&&b.pitLift!=null)for(var shaft:geometry(l,s).shafts())if(shaft.pit().equals(p)&&shaft.rise()==b.pitLift.rise())return;
            PitLift.remove(l,b);
        }
        @Override public int tankCapacity(){return 0;}
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            var site=DeepLodeReserves.observe(l,p);
            return site==null||!site.lode().present()?Component.translatable("status.veilmatics.pit.empty"):
                Component.translatable("status.veilmatics.pit.reserve",ore(site).getDefaultInstance().getHoverName(),site.lode().grade(),site.remaining());
        }
    }
    public static VoxelPlantBlock guide(Properties p){return new VoxelPlantBlock(p,FAMILY,TRACK,false){
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return GUIDE;}
    };}
    public static final class Sheave extends VoxelPlantBlock{
        public static final EnumProperty<Direction> LIP=BlockStateProperties.HORIZONTAL_FACING;
        public static final BooleanProperty ROLLING=BooleanProperty.create("hoisting");
        private static final Map<Direction,VoxelShape> SHAPES=Shapes.rotateHorizontal(SHEAVE);
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return SHAPES.get(s.getValue(LIP));}
        @Override protected boolean shapeChanged(BlockState old,BlockState next){return false;}
        public Sheave(Properties p){super(p,FAMILY,WHEEL,false);registerDefaultState(defaultBlockState().setValue(LIP,Direction.NORTH).setValue(ROLLING,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(LIP,ROLLING);}
        @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> near){
            if(s.getValue(FORMED))for(var d:H){var n=near.apply(p.relative(d));if(n!=null&&n.getBlock() instanceof Tippler&&n.getValue(Tippler.FACE)==d)return s.setValue(LIP,d);}
            return s.setValue(LIP,Direction.NORTH).setValue(ROLLING,false);
        }
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(LIP,Direction.NORTH).setValue(ROLLING,false);}
    }
    public static final class Tippler extends VoxelPlantBlock{
        public static final EnumProperty<Direction> FACE=BlockStateProperties.HORIZONTAL_FACING;
        private static final Map<Direction,VoxelShape> SHAPES=Shapes.rotateHorizontal(TIPPER);
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return SHAPES.get(s.getValue(FACE));}
        public Tippler(Properties p){super(p,FAMILY,TIP,false);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){return defaultBlockState().setValue(FACE,ctx.getHorizontalDirection().getOpposite());}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return a.getValue(FACE)!=b.getValue(FACE);}
        @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),Component.translatable("status.veilmatics.pit.delivery"));}
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState state){
            var s=VoxelPlant.read(l,p);if(!s.formed())return s.message();
            for(var shaft:geometry(l,s).shafts())if(shaft.tips().contains(p))
                return Component.translatable("status.veilmatics.pit.landing",shaft.travel(p),shaft.cost(p));
            return Component.translatable("status.veilmatics.pit.build");
        }
    }
    @Override public int tankCapacity(){return 0;}
    @Override public boolean acceptsPower(BlockState s,Direction face){return face==null||!joined(s,face);}
    record Shaft(BlockPos pit,BlockPos crown,int rise,List<BlockPos> tips,List<BlockPos> drives){
        int travel(BlockPos tip){return tip.getY()-pit.getY();}
        int cost(BlockPos tip){return MineCycle.ENERGY_J+(travel(tip)-2)*500;}
        int joules(){return MineCycle.ENERGY_J+(rise-2)*500;}
    }
    record Layout(VoxelPlant.Snapshot shape,List<Shaft> shafts,Set<BlockPos> live){}
    static List<Shaft> survey(VoxelPlant.Snapshot shape){
        var result=new ArrayList<Shaft>();
        for(var base:shape.parts().values()){
            if(!base.role().equals(FOOT)||!base.exposed(Direction.DOWN))continue;
            var p=base.pos().above();int guides=0;var part=shape.parts().get(p);
            while(part!=null&&part.role().equals(TRACK)){guides++;p=p.above();part=shape.parts().get(p);}
            if(guides==0||part==null||!part.role().equals(WHEEL))continue;
            var tips=new ArrayList<BlockPos>();
            // Landings on the *same* rails can discharge to different factory floors.
            // Only the crown terminates the cable; a missing rail still invalidates
            // the shaft. One lift owns every intermediate and top-floor opening.
            for(int y=2;y<=guides+1;y++)for(var d:H){
                var pos=base.pos().above(y).relative(d);var tip=shape.parts().get(pos);
                if(tip!=null&&tip.state().getBlock() instanceof Tippler&&tip.state().getValue(Tippler.FACE)==d&&tip.exposed(d))tips.add(pos);
            }
            if(!tips.isEmpty()){
                var drives=new ArrayList<BlockPos>();
                for(var side:H){
                    var seat=base.pos().relative(side);var drive=shape.parts().get(seat);
                    if(drive!=null&&drive.state().getBlock() instanceof PitCapstan&&drive.state().getValue(PitCapstan.FACE)==side
                            &&drive.exposed(side))drives.add(seat);
                }
                result.add(new Shaft(base.pos(),p,guides+1,List.copyOf(tips),List.copyOf(drives)));
            }
        }
        result.sort(Comparator.comparing(Shaft::pit));return List.copyOf(result);
    }
    @Override protected boolean accepts(VoxelPlant.Snapshot s){return !survey(s).isEmpty();}
    @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return accepts(s)?null:Component.translatable("status.veilmatics.pit.build");}
    @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){if(s.formed())l.scheduleTick(p,this,1);}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState state){
        var shape=VoxelPlant.read(l,p);if(!shape.formed())return shape.message();
        var stations=geometry(l,shape).shafts();int online=0,stock=0;var sites=new HashSet<Long>();
        for(var shaft:stations){var site=site(l,shaft);if(site==null)continue;
            if(site.remaining()>0)online++;var layer=site.lode();if(sites.add(((long)layer.cellX()<<32)|Integer.toUnsignedLong(layer.cellZ())))stock+=site.remaining();}
        return Component.translatable("status.veilmatics.pit.drive",online,stations.size(),stock);
    }
    private static DeepLodeReserves.@Nullable Observation site(ServerLevel l,Shaft shaft){
        var floor=shaft.pit().below();var b=PowerCableBlock.loaded(l,floor);
        if(b==null||b.hasBlockEntity()||!(b.is(BlockTags.ORES)||GeologicSamplerItem.rock(b))
                ||!b.isCollisionShapeFullBlock(l,floor)||!b.isFaceSturdy(l,floor,Direction.UP))return null;
        var s=DeepLodeReserves.observe(l,shaft.pit());return s!=null&&s.lode().present()?s:null;
    }
    private static Item ore(DeepLodeReserves.Observation s){return s.lode().material()==DeepLodes.Material.IRON?Items.RAW_IRON:Items.RAW_COPPER;}
    /// The configured chute must face an actual exterior slot beside its sheave.
    /// In particular a decorative beam with the same silhouette cannot feed a belt.
    static boolean openTip(ServerLevel l,BlockPos tip,Direction face){
        if(!face.getAxis().isHorizontal()||!TransportBlockEntity.available(l,tip)||SignalLanes.held(l,tip))return false;
        var state=PowerCableBlock.loaded(l,tip);
        if(state==null||!(state.getBlock() instanceof Tippler)||state.getValue(Tippler.FACE)!=face)return false;
        var body=VoxelPlant.read(l,tip);var end=body.parts().get(tip);
        var head=body.parts().get(tip.relative(face.getOpposite()));
        if(!body.formed()||end==null||!end.exposed(face)||head==null||!(head.role().equals(WHEEL)||head.role().equals(TRACK)))return false;
        // A nearby loose guide is not a working mine. The server's staged
        // ticket supplies the confirmed shaft; conveyor probes also require it.
        return geometry(l,body).outlets().contains(tip);
    }

    /// Meter each physical ore unit on a belt as its share of a real skip.
    /// A whole grade costs exactly one lift. Near the seam's end the last
    /// shorter skip still adds to the full lift bill, without reserving ore
    /// that has not yet reached the belt. The saved seam already supplies
    /// the phase, so a reload cannot round the price again.
    static int beltShare(int lift,DeepLodeReserves.Observation site){
        var deposit=site.lode();int left=site.remaining(),grade=deposit.grade();
        int tail=deposit.initialUnits()%grade;
        int group=tail>0&&left<=tail?tail:grade;
        long units=left<=tail?left:left-tail;
        return (int)(units*lift/group-(units-1)*lift/group);
    }

    private record Ticket(DeepLodeReserves.Observation site,BlockPos tip,BlockPos to,Direction face,
                          ElectricWorkshopBlock.@Nullable Batch shipment,@Nullable TransportBlockEntity belt,int pieces,int cost){}
    private static @Nullable Ticket stage(ServerLevel l,VoxelPlant.Snapshot s,Shaft shaft,long turn){
        if(SignalLanes.held(l,shaft.pit()))return null;var site=site(l,shaft);if(site==null||site.remaining()==0)return null;
        var raw=ore(site);int n=Math.min(site.remaining(),site.lode().grade());
        for(int i=0;i<shaft.tips().size();i++){
            var tip=shaft.tips().get(Math.floorMod(turn+i,shaft.tips().size()));var part=s.parts().get(tip);
            var holder=ProcessBuffer.get(l,shaft.pit(),false);
            if(holder==null)return null;
            if(holder.pitDestination!=null&&holder.joules()>0&&shaft.tips().contains(holder.pitDestination)&&!tip.equals(holder.pitDestination))continue;
            if(SignalLanes.held(l,tip))continue;
            var direction=part.state().getValue(Tippler.FACE);var dest=tip.relative(direction);
            if(!ComparatorOutput.canNotify(l,dest))continue;
            if(TransportBlockEntity.present(l,dest) instanceof TransportBlockEntity belt
                    &&belt.receivePitOre(l,tip,direction,new ItemStack(raw),false)){
                return new Ticket(site,tip,dest,direction,null,belt,1,beltShare(shaft.cost(tip),site));
            }
            var bin=MechanicalPressBlock.inventory(l,dest);if(bin==null)continue;
            var tx=new ElectricWorkshopBlock.Batch(l);
            if(tx.sharedReserve(bin,dest,raw,n))return new Ticket(site,tip,dest,direction,tx,null,n,shaft.cost(tip));
        }
        return null;
    }
    private static void mark(ServerLevel l,BlockPos p,boolean live){var s=l.getBlockState(p);
        if(s.getBlock() instanceof Sheave&&s.getValue(Sheave.ROLLING)!=live)l.setBlock(p,s.setValue(Sheave.ROLLING,live),Block.UPDATE_CLIENTS);
        else if(s.getBlock() instanceof PitCapstan&&s.getValue(PitCapstan.DRIVING)!=live)l.setBlock(p,s.setValue(PitCapstan.DRIVING,live),Block.UPDATE_CLIENTS);}
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
        super.tick(s,l,p,r);var shape=VoxelPlant.read(l,p);if(!shape.formed()||!p.equals(shape.core()))return;
        l.scheduleTick(p,this,PowerWindow.TICKS);var source=ProcessBuffer.get(l,p,false);if(source==null)return;
        var layout=CACHE.get(source);if(layout==null||layout.shape()!=shape){
            layout=new Layout(shape,geometry(l,shape).shafts(),new HashSet<>());CACHE.put(source,layout);
            for(var station:layout.shafts()){
                if(l.getBlockState(station.crown()).getValue(Sheave.ROLLING))layout.live().add(station.crown());
                for(var drive:station.drives())if(l.getBlockState(drive).getValue(PitCapstan.DRIVING))layout.live().add(drive);
            }
        }
        var live=new HashSet<BlockPos>();if(!SignalLanes.held(l,p))lift(l,p,source,layout,live);
        for(var shaft:layout.shafts())if(!live.contains(shaft.crown())){
            var holder=ProcessBuffer.get(l,shaft.pit(),false);
            if(holder!=null)PitLift.parked(l,holder,shaft.rise());
        }
        for(var prev:layout.live())if(!live.contains(prev))mark(l,prev,false);
        for(var now:live)if(!layout.live().contains(now))mark(l,now,true);layout.live().clear();layout.live().addAll(live);
    }
    private static void lift(ServerLevel l,BlockPos p,ProcessBuffer source,Layout layout,Set<BlockPos> live){
        long t=l.getGameTime()/PowerWindow.TICKS;var shape=layout.shape();var active=new ArrayList<Shaft>();int need=0;
        for(int i=0;i<layout.shafts().size();i++){
            var shaft=layout.shafts().get(Math.floorMod(t+i,layout.shafts().size()));var b=ProcessBuffer.get(l,shaft.pit(),false);
            var job=b==null?null:stage(l,shape,shaft,t);
            if(job==null)continue;active.add(shaft);
            // A physical shaft clutch has priority. A stalled torque source
            // does not silently buy power from the house's electrical circuit.
            if(shaft.drives().isEmpty())need+=Math.clamp(job.cost()-b.joules(),0,500);
        }
        if(active.isEmpty())return;int balance=source.joules();if(need>balance)source.store(balance+PowerCableBlock.transfer(l,p,null,need-balance,need,true));
        for(var shaft:active){
            if(source.isRemoved()||VoxelPlant.read(l,p)!=shape||SignalLanes.held(l,p))return;
            var b=ProcessBuffer.get(l,shaft.pit(),false);var ticket=stage(l,shape,shaft,t);if(b==null||ticket==null)continue;
            int cost=ticket.cost(),credit=b.joules();
            int paid;
            if(shaft.drives().isEmpty()){paid=Math.min(source.joules(),Math.clamp(cost-credit,0,500));if(paid>0)source.store(source.joules()-paid);}
            else paid=PitCapstan.pull(l,shape,shaft,ticket.tip(),cost-credit,live);
            if(paid>0){b.pitDestination=ticket.tip();b.store(credit+paid);live.add(shaft.crown());PitLift.set(l,b,shaft.rise(),shaft.travel(ticket.tip()),ticket.site().lode().material()==DeepLodes.Material.COPPER,cost,credit,paid);}
            if(b.joules()<cost)continue;
            boolean sent=DeepLodeReserves.extractObserved(l,shaft.pit(),ticket.site(),ticket.site().lode().material(),ticket.pieces(),()->{
                if(b.isRemoved()||source.isRemoved()||VoxelPlant.read(l,p)!=shape||!ComparatorOutput.canNotify(l,ticket.to())||
                        SignalLanes.held(l,shaft.pit())||SignalLanes.held(l,ticket.tip())||SignalLanes.held(l,p)||b.joules()<cost)return false;
                int work=b.joules();
                var belt=ticket.belt();
                if(belt!=null){
                    var piece=new ItemStack(ore(ticket.site()));
                    if(!belt.receivePitOre(l,ticket.tip(),ticket.face(),piece,false))return false;
                    b.store(work-cost);
                    if(!belt.receivePitOre(l,ticket.tip(),ticket.face(),piece,true)){
                        b.store(work);
                        return false;
                    }
                    return true;
                }
                var shipment=ticket.shipment();
                if(shipment==null)return false;
                b.store(work-cost);shipment.release();return true;});
            if(sent){b.pitDestination=null;b.setChanged();live.add(shaft.crown());WorkshopMeter.observe(source,l.getGameTime(),ore(ticket.site()),ticket.pieces(),true);}
        }
    }
}
