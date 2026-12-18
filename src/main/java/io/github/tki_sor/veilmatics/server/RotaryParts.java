package io.github.tki_sor.veilmatics.server;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;
public class RotaryParts extends VoxelPlantBlock {
    static final String T="status.veilmatics.dynamo.";
    RotaryParts(Properties p,String role,boolean core){super(p,"rotary_machine",role,core);}
    public static RotaryParts yoke(Properties p){return new RotaryParts(p,"return_iron",false);}
    public static RotaryParts cheek(Properties p){return new RotaryParts(p,"rotor_cheek",false);}
    @Override public BlockState formSurface(BlockState st,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> near){
        if(role().equals("return_iron")&&st.getValue(FORMED))for(var d:Direction.values()){
            var adj=near.apply(p.relative(d));boolean good=adj!=null&&adj.getBlock() instanceof RotaryParts q&&
                (q.role().equals("return_iron")||q.role().equals("pole_shoe")&&adj.getValue(Face.FACE)!=d.getOpposite()
                 ||(q.role().equals("series_limb")||q.role().equals("magnetic_switch"))&&adj.getValue(Axial.AXIS)==d.getAxis());
            st=st.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),good);
        }return st;
    }
    public static class Axial extends RotaryParts {
        public static final EnumProperty<Direction.Axis> AXIS=BlockStateProperties.AXIS;
        Axial(Properties p,String role){super(p,role,false);registerDefaultState(defaultBlockState().setValue(AXIS,Direction.Axis.Y));}
        public static Axial hub(Properties p){return new Axial(p,"dynamo_rotor");}
        public static Axial coil(Properties p){return new Axial(p,"series_limb");}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(AXIS);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(AXIS,c.getClickedFace().getAxis());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(AXIS,r.rotate(Direction.fromAxisAndDirection(s.getValue(AXIS),Direction.AxisDirection.POSITIVE)).getAxis());}
    }
    /// A physical gap opens only the return it is installed in. Its copper and
    /// its neighbours remain part of the machine, even with all fields switched off.
    public static final class Contactor extends Axial {
        public static final BooleanProperty OPEN=BlockStateProperties.POWERED;
        public Contactor(Properties p){super(p,"magnetic_switch");registerDefaultState(defaultBlockState().setValue(OPEN,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(OPEN);}
        @Override protected BlockState planState(BlockState live){return super.planState(live).setValue(OPEN,false);}
        private void sample(ServerLevel l,BlockPos p){
            var live=l.getBlockState(p);if(!live.is(this)||!l.isAreaLoaded(p,1))return;
            boolean open=SignalLanes.held(l,p);if(open==live.getValue(OPEN))return;
            l.setBlock(p,live.setValue(OPEN,open),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);VoxelPlant.changed(l,p);
        }
        @Override protected void onPlace(BlockState s,Level l,BlockPos p,BlockState old,boolean moved){
            super.onPlace(s,l,p,old,moved);if(!old.is(this)&&l instanceof ServerLevel server)server.scheduleTick(p,this,1);
        }
        @Override protected void neighborChanged(BlockState s,Level l,BlockPos p,Block src,net.minecraft.world.level.redstone.@Nullable Orientation orientation,boolean moved){
            super.neighborChanged(s,l,p,src,orientation,moved);if(l instanceof ServerLevel server)sample(server,p);
        }
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,net.minecraft.util.RandomSource rand){sample(l,p);super.tick(l.getBlockState(p),l,p,rand);}
        @Override protected boolean shouldRedstoneWireConnectTo(BlockState s,net.minecraft.world.level.BlockGetter l,BlockPos p,@Nullable Direction d){return d!=null;}
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){return Component.translatable(T+(s.getValue(OPEN)?"field_open":"field_closed"));}
    }
    public static class Face extends RotaryParts {
        public static final EnumProperty<Direction> FACE=BlockStateProperties.FACING;
        Face(Properties p,String role,boolean core){super(p,role,core);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
        public static Face pole(Properties p){return new Face(p,"pole_shoe",false);}
        public static Face through(Properties p){return new Face(p,"through_bearing",false);}
        @Override protected boolean admitsJoint(BlockState s,Direction side){
            return !"through_bearing".equals(role())||s.getValue(FACE)!=side;
        }
        public static Face tail(Properties p){return new Face(p,"dynamo_tail",false);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getClickedFace());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
    }
    public static final class Bearing extends Face implements EnergyBuffer.Host{
        public static final BooleanProperty GENERATING=BooleanProperty.create("generating");
        public Bearing(Properties p){super(p,"dynamo_bearing",true);registerDefaultState(defaultBlockState().setValue(GENERATING,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(GENERATING);}
        @Override protected boolean admitsJoint(BlockState s,Direction d){return s.getValue(FACE)!=d;}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return RotaryField.read(s)!=null;}
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return s.formed()?null:Component.translatable(T+"assembly");}
        @Override public RotaryMachine newBlockEntity(BlockPos p,BlockState s){return new RotaryMachine(p,s);}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot snap){if(TransportBlockEntity.present(l,p) instanceof RotaryMachine m)m.bind(l,snap);}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player who,BlockHitResult h){
            if(!who.isSecondaryUseActive()||!who.getMainHandItem().isEmpty()||!who.getOffhandItem().isEmpty())return super.useWithoutItem(s,l,p,who,h);
            if(l instanceof ServerLevel w && who instanceof ServerPlayer player && MachinePorts.permitted(player,w,p)){var v=s.cycle(GENERATING);w.setBlock(p,v,Block.UPDATE_ALL);VoxelPlant.changed(w,p);who.sendOverlayMessage(Component.translatable(T+(v.getValue(GENERATING)?"generator":"motor")));}return InteractionResult.SUCCESS;
        }
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,net.minecraft.util.RandomSource r){super.tick(s,l,p,r);if(TransportBlockEntity.present(l,p) instanceof RotaryMachine m)m.sync(l);}
    }
    public static final class Brush extends Face implements PowerPlant,PowerInlet{
        public Brush(Properties p){super(p,"dynamo_brush",false);}
        @Override protected boolean admitsJoint(BlockState s,Direction d){return s.getValue(FACE)!=d;}
        @Override public boolean acceptsPower(BlockState s,Direction face){return s.getValue(FACE)==face&&s.getValue(FORMED);}
        @Override public Direction defaultOutlet(BlockState s){return s.getValue(FACE);}
        @Override public int ratedW(){return 8000;}
        @Override public int installedW(ServerLevel l,BlockPos p,BlockState s){var m=RotaryMachine.at(l,p);return m!=null&&m.generating()?m.plan.watts():0;}
        @Override public int generate(ServerLevel l,BlockPos p,BlockState s,Direction out,int j,boolean exact,boolean commit){var m=RotaryMachine.at(l,p);return m==null||s.getValue(FACE)!=out?0:m.generate(l,j,exact,commit);}
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){var m=RotaryMachine.at(l,p);return m==null?Component.translatable(T+"assembly"):m.readout();}
}
