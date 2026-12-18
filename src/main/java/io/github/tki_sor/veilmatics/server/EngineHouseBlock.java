package io.github.tki_sor.veilmatics.server;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

public class EngineHouseBlock extends VoxelPlantBlock {
    static final String FAMILY="reciprocating_engine";
    static final String KEY="status.veilmatics.engine_house.";
    EngineHouseBlock(Properties p,String role,boolean core){super(p,FAMILY,role,core);}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var shape=VoxelPlant.read(l,p);var core=EngineShaft.core(l,shape);
        if(core==null)return shape.formed()?shape.message():Component.translatable(KEY+"form");
        var g=core.works;
        return Component.translatable(KEY+"read",g.bank().size(),g.travel(),g.teeth(),g.perWindow(),core.stored());
    }
    public static class Axial extends EngineHouseBlock {
        public static final EnumProperty<Direction.Axis> AXIS=BlockStateProperties.AXIS;
        Axial(Properties p,String role,boolean core){super(p,role,core);registerDefaultState(defaultBlockState().setValue(AXIS,Direction.Axis.X));}
        public static Axial guide(Properties p){return new Axial(p,"crosshead",false);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(AXIS);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(AXIS,c.getClickedFace().getAxis());}
        @Override protected BlockState rotate(BlockState s,Rotation r){var axis=s.getValue(AXIS);var d=Direction.fromAxisAndDirection(axis,Direction.AxisDirection.POSITIVE);return super.rotate(s,r).setValue(AXIS,r.rotate(d).getAxis());}
    }
    public static final class Bed extends Axial implements EnergyBuffer.Host{
        public Bed(Properties p){super(p,"bearing",true);}
        @Override public EngineShaft newBlockEntity(BlockPos p,BlockState s){return new EngineShaft(p,s);}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return EngineBanks.read(s).ready();}
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return s.formed()?null:Component.translatable(KEY+"form");}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){if(TransportBlockEntity.present(l,p) instanceof EngineShaft w){w.bind(l,s);
            if(w.works.ready()&&!w.works.waterEnds().isEmpty()&&!l.getBlockTicks().hasScheduledTick(p,this))l.scheduleTick(p,this,2);}}
        @Override protected void tick(BlockState state,ServerLevel l,BlockPos p,net.minecraft.util.RandomSource r){var w=EngineShaft.core(l,VoxelPlant.read(l,p));
            if(w!=null&&w.works.ready()&&!w.works.waterEnds().isEmpty()){boolean moved=w.pump(l);l.scheduleTick(p,this,moved?10:30);}}
    }
    public static final class Crank extends Axial{
        // The throw's hand moves valve timing and crank phase, not the orientation of the entire machine.
        public static final IntegerProperty THROW=IntegerProperty.create("throw_index",0,3);
        public Crank(Properties p){super(p,"crank",false);registerDefaultState(defaultBlockState().setValue(THROW,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(THROW);}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player who,BlockHitResult hit){
            if(!who.isSecondaryUseActive()||!MachineHints.handsEmpty(who))return super.useWithoutItem(s,l,p,who,hit);
            if(l instanceof ServerLevel server&&who instanceof ServerPlayer u&&MachinePorts.permitted(u,server,p)){var next=s.cycle(THROW);l.setBlockAndUpdate(p,next);VoxelPlant.changed(server,p);u.sendOverlayMessage(Component.translatable(KEY+"phase",next.getValue(THROW)*90));}return InteractionResult.SUCCESS;}
    }
    public static final class Fitting extends EngineHouseBlock{
        public static final EnumProperty<Direction> FACE=BlockStateProperties.FACING;
        public enum Job{CYLINDER,ADMISSION,EXHAUST,OUTPUT}
        final Job job;
        private Fitting(Properties p,Job j){super(p,j.name().toLowerCase(java.util.Locale.ROOT),false);job=j;registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
        public static Fitting cylinder(Properties p){return new Fitting(p,Job.CYLINDER);}
        public static Fitting valve(Properties p){return new Fitting(p,Job.ADMISSION);}
        public static Fitting exhaust(Properties p){return new Fitting(p,Job.EXHAUST);}
        public static Fitting output(Properties p){return new Fitting(p,Job.OUTPUT);}
        @Override protected boolean admitsJoint(BlockState s,Direction d){return job==Job.CYLINDER||d!=s.getValue(FACE);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),Component.translatable(KEY+job.name().toLowerCase(java.util.Locale.ROOT)));}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,job==Job.CYLINDER?c.getClickedFace().getOpposite():c.getClickedFace());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
        static boolean output(BlockState s){return s.getBlock() instanceof Fitting f&&f.job==Job.OUTPUT;}
    }
}
