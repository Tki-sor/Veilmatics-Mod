package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// A fire can serve multiple vertical shafts without turning their bounding
/// box into a machine. Only an upper cross-flue may preheat the next charge.
public final class FiringTower extends VoxelPlantBlock implements ProcessBuffer.Host {
    public static final String FAMILY="shaft_kiln",FIRE="firebox",DRAW="draw_arch",BELL="charge_bell",COURSE="fire_course",FLUE="fume_duct";
    public static final EnumProperty<Direction> FACE=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LIT=BlockStateProperties.LIT;
    static final Direction[] FACES=Direction.values();
    static Component text(String k,Object...a){return Component.translatable("status.veilmatics.shaftkiln."+k,a);}
    public FiringTower(Properties props){super(props,FAMILY,FIRE,true);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
    @Override public int tankCapacity(){return 0;}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACE);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
    @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),text("fuel"));}
    @Override protected boolean accepts(VoxelPlant.Snapshot s){return !geometry(s).banks().isEmpty();}
    @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return text("shape");}
    @Override protected void plantChanged(ServerLevel level,BlockPos pos,VoxelPlant.Snapshot snapshot){
        if(!snapshot.formed())return;
        var holder=ProcessBuffer.get(level,pos,false);
        var banks=holder==null?geometry(snapshot).banks():geometry(holder,snapshot).banks();
        var usable=new HashSet<BlockPos>();for(var bank:banks)usable.addAll(bank.rings());
        for(var part:snapshot.parts().values())if(part.role().equals(COURSE)&&!usable.contains(part.pos())){
            var live=PowerCableBlock.loaded(level,part.pos());
            if(live!=null&&live.getBlock() instanceof Course&&live.getValue(LIT))
                level.setBlock(part.pos(),live.setValue(LIT,false),Block.UPDATE_CLIENTS);
        }
        level.scheduleTick(pos,this,1);
    }
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource random){BurningFloor.drive(l,p);}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState st){return BurningFloor.readout(l,p);}
    public static class Flue extends VoxelPlantBlock{
        private static final VoxelShape HUB=box(3,3,3,13,13,13);
        private static final VoxelShape[] FOOTPRINTS=new VoxelShape[64];
        private static final VoxelShape BARE=Shapes.or(HUB,box(3,3,0,13,13,16));
        static{
            var arm=new VoxelShape[]{box(3,0,3,13,3,13),box(3,13,3,13,16,13),box(3,3,0,13,13,3),box(3,3,13,13,13,16),box(0,3,3,3,13,13),box(13,3,3,16,13,13)};
            for(int i=0;i<64;i++){var s=HUB;for(var d:Direction.values())if((i&(1<<d.get3DDataValue()))!=0)s=Shapes.or(s,arm[d.get3DDataValue()]);FOOTPRINTS[i]=s.optimize();}
        }
        Flue(Properties p){super(p,FAMILY,FLUE,false);}
        public static Flue make(Properties p){return new Flue(p);}
        @Override public BlockState formSurface(BlockState state,BlockPos pos,java.util.function.Function<BlockPos,@Nullable BlockState> neighbours){
            if(!state.getValue(FORMED))return state;
            // The structural snapshot still includes brackets. Smoke arms only
            // meet other ducts and the three actual valves, never through a frame.
            for(var d:Direction.values())if(joined(state,d)){
                var n=neighbours.apply(pos.relative(d));
                if(n==null||!(n.getBlock() instanceof Flue||n.getBlock() instanceof KilnDryingRack&&KilnDryingRack.couples(n,d.getOpposite(),state)||n.getBlock() instanceof FiringTower||n.getBlock() instanceof Port||n.getBlock() instanceof KilnRecuperator&&n.getValue(KilnRecuperator.IN)==d))
                    state=state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),false);
            }return state;
        }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
            if(!s.getValue(FORMED))return BARE;int mask=0;
            for(var d:Direction.values())if(joined(s,d))mask|=1<<d.get3DDataValue();return FOOTPRINTS[mask];
        }
    }
    public static class Course extends VoxelPlantBlock{
        public Course(Properties p){super(p,FAMILY,COURSE,false);registerDefaultState(defaultBlockState().setValue(LIT,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(LIT);}
        private static final VoxelShape LINING=Shapes.or(Block.box(0,0,0,16,16,4),Block.box(0,0,12,16,16,16),Block.box(0,0,4,4,16,12),Block.box(12,0,4,16,16,12));
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return LINING;}
        @Override protected boolean shapeChanged(BlockState before,BlockState after){return super.shapeChanged(before.setValue(LIT,false),after.setValue(LIT,false));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(LIT,false);}
        @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> peek){return s.getValue(FORMED)?s:s.setValue(LIT,false);}
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){return BurningFloor.readout(l,p);}
    }
    public static class Port extends VoxelPlantBlock implements ProcessBuffer.Host {
        public Port(Properties p,String role){super(p,FAMILY,role,false);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
        @Override public int tankCapacity(){return 0;}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
        @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),text(role().equals(BELL)?"load":"draw"));}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return KilnCastingShapes.port(s.getValue(FACE),role().equals(BELL));}
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){return BurningFloor.readout(l,p);}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player u,BlockHitResult h){
            if(u.isSecondaryUseActive()&&MachineHints.handsEmpty(u)){
                if(w instanceof ServerLevel l && u instanceof ServerPlayer sp && MachinePorts.permitted(sp,l,p)){
                    var store=ProcessBuffer.get(l,p,false);if(store!=null&&store.hatch!=null)store.hatch.collect(sp);
                }return InteractionResult.SUCCESS;
            }return super.useWithoutItem(s,w,p,u,h);
        }
    }
    public static final int COAL_UNITS=8, KELP_BLOCK_UNITS=20;
    /// The vanilla block burns for 4,001 ticks: 20 complete furnace operations.
    /// The last tick does not create a twenty-first firing. Loose kelp is not fuel.
    public static int fuelUnits(Item item){
        return item==Items.COAL||item==Items.CHARCOAL?COAL_UNITS:item==Items.DRIED_KELP_BLOCK?KELP_BLOCK_UNITS:0;
    }
    public static int chargeCapacity(int courses){return Math.min(16,2+2*courses);}
    public static int chargeTicks(int courses){return 40+10*Math.min(8,courses);}
    public record Charge(String key,Item raw,Item out){}
    public static java.util.List<Charge> charges(){return Arrays.stream(BurningFloor.Kind.values())
        .map(k->new Charge(k.name().toLowerCase(Locale.ROOT),k.raw,k.out)).toList();}
    record Shaft(BlockPos arch,BlockPos bell,Direction outlet,Direction intake,List<BlockPos> rings,Set<Integer> headers){
        int capacity(){return chargeCapacity(rings.size());}
        int cycle(){return chargeTicks(rings.size());}
    }
    record Layout(VoxelPlant.Snapshot structure,List<Shaft> banks,List<BlockPos> dampers, Map<Integer,List<BlockPos>> trays){}
    private static final Map<ProcessBuffer,Layout> CACHE=new WeakHashMap<>();
    private static boolean is(VoxelPlant.Snapshot s,BlockPos p,String role){var a=s.parts().get(p);return a!=null&&a.role().equals(role);}
    private static Set<Integer> flues(Map<BlockPos,Integer> ducts,BlockPos pos){var near=new HashSet<Integer>();for(var d:FACES){var id=ducts.get(pos.relative(d));if(id!=null)near.add(id);}return near;}
    static Layout geometry(VoxelPlant.Snapshot s){
        if(s.core()==null)return new Layout(s,List.of(),List.of(),Map.of());
        var ducts=new HashMap<BlockPos,Integer>();int id=0;
        for(var part:s.parts().values()){
            if(!part.role().equals(FLUE)||ducts.containsKey(part.pos()))continue;
            id++;var queue=new ArrayDeque<BlockPos>();queue.add(part.pos());ducts.put(part.pos(),id);
            while(!queue.isEmpty()){var p=queue.removeFirst();for(var d:FACES){var n=p.relative(d);
                if(is(s,n,FLUE)&&ducts.putIfAbsent(n,id)==null)queue.addLast(n);}}
        }
        var bottom=flues(ducts,s.core());var lines=new ArrayList<Shaft>();
        for(var pad:s.parts().values()){
            if(!pad.role().equals(DRAW)||pad.pos().distManhattan(s.core())!=1&&Collections.disjoint(bottom,flues(ducts,pad.pos())))continue;
            var rings=new ArrayList<BlockPos>();var at=pad.pos().above();
            while(is(s,at,COURSE)){rings.add(at);at=at.above();}
            if(rings.isEmpty()||!is(s,at,BELL))continue;var target=s.parts().get(at);
            var input=target.state().getValue(FACE);var output=pad.state().getValue(FACE);
            if(!target.exposed(Direction.UP)&&!target.exposed(input)||!pad.exposed(output)&&!pad.exposed(Direction.DOWN))continue;
            var top=flues(ducts,at);top.removeAll(bottom);
            lines.add(new Shaft(pad.pos(),at,output,input,List.copyOf(rings),Set.copyOf(top)));
        }
        lines.sort(Comparator.comparing(Shaft::arch));return new Layout(s,List.copyOf(lines),KilnRecuperator.working(s,ducts,bottom,lines),KilnDryingRack.banks(s,ducts));
    }
    static Layout geometry(ProcessBuffer core,VoxelPlant.Snapshot s){var a=CACHE.get(core);if(a==null||a.structure()!=s){a=geometry(s);CACHE.put(core,a);}return a;}
    static boolean exposed(ServerLevel l,BlockPos p,Direction side,String role){
        var s=VoxelPlant.read(l,p);var part=s.formed()?s.parts().get(p):null;
        return part!=null&&part.role().equals(role)&&part.exposed(side);
    }
    static WorkshopHatch.Admission admit(ServerLevel l,ProcessBuffer b,Direction face,ItemStack stack,boolean commit){
        var st=b.getBlockState();var pos=b.getBlockPos();boolean fuel=st.getBlock() instanceof FiringTower;
        if(fuel?fuelUnits(stack.getItem())==0:BurningFloor.Kind.get(stack.getItem())==null)return WorkshopHatch.Admission.WRONG_RECIPE;
        if(!stack.getComponentsPatch().isEmpty())return WorkshopHatch.Admission.WRONG_RECIPE;
        if(!(face==st.getValue(FACE)||!fuel&&face==Direction.UP)||!exposed(l,pos,face,fuel?FIRE:BELL))return WorkshopHatch.Admission.WRONG_FACE;
        return WorkshopHatch.collect(b,fuel?MachinePorts.Role.FUEL:MachinePorts.Role.FEED,stack,16,commit);
    }
}
