package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import org.jspecify.annotations.Nullable;

/// A damper from a real heat bridge, with a separate rear outlet into the
/// lower firing gallery. Its closed plate never stores imaginary heat.
public final class KilnRecuperator extends VoxelPlantBlock {
    static final String ROLE="damper";
    public static final EnumProperty<Direction> IN=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty OPEN=BooleanProperty.create("open");
    public KilnRecuperator(Properties p){super(p,FiringTower.FAMILY,ROLE,false);registerDefaultState(defaultBlockState().setValue(IN,Direction.NORTH).setValue(OPEN,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(IN,OPEN);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(IN,c.getHorizontalDirection().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(IN,r.rotate(s.getValue(IN)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(IN,m.mirror(s.getValue(IN)));}
    private static final Map<Direction,net.minecraft.world.phys.shapes.VoxelShape> CASE=net.minecraft.world.phys.shapes.Shapes.rotateHorizontal(net.minecraft.world.phys.shapes.Shapes.or(
            box(1.5,.75,0,4.3,12.3,16),box(11.7,.75,0,14.5,12.3,16),box(4.3,1,0,11.7,3.5,16),box(4.3,10,0,11.7,12.3,16),
            box(.55,5.2,4.7,2.15,8.5,8.1),box(13.8,5.2,4.7,15.7,10.35,8.1)));
    private static final Map<Direction,net.minecraft.world.phys.shapes.VoxelShape> SHUT=net.minecraft.world.phys.shapes.Shapes.rotateHorizontal(box(4.2,3.5,5.85,11.8,10,7.05));
    @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState s,net.minecraft.world.level.BlockGetter l,BlockPos p,net.minecraft.world.phys.shapes.CollisionContext c){
        return (s.getValue(OPEN)?CASE:CLOSED).get(s.getValue(IN));
    }
    private static final Map<Direction,net.minecraft.world.phys.shapes.VoxelShape> CLOSED;
    static{var boxes=new EnumMap<Direction,net.minecraft.world.phys.shapes.VoxelShape>(Direction.class);
        for(var d:Direction.Plane.HORIZONTAL)boxes.put(d,net.minecraft.world.phys.shapes.Shapes.or(CASE.get(d),SHUT.get(d)));CLOSED=Map.copyOf(boxes);}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(OPEN,false),b.setValue(OPEN,false));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(OPEN,false);}
    @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> neighbours){return s.getValue(FORMED)?s:s.setValue(OPEN,false);}
    @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(IN),FiringTower.text("heat_in"));}
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){if(s.getValue(OPEN)) l.setBlock(p,s.setValue(OPEN,false),UPDATE_CLIENTS);}
    static List<BlockPos> working(VoxelPlant.Snapshot s,Map<BlockPos,Integer> ducts,Set<Integer> firingLines,List<FiringTower.Shaft> shafts){
        var ductsIn=new ArrayList<BlockPos>();
        for(var part:s.parts().values())if(part.role().equals(ROLE)){
            var inlet=part.state().getValue(IN);if(!part.exposed(inlet))continue;
            var back=part.pos().relative(inlet.getOpposite());var line=ducts.get(back);
            if(back.equals(s.core())||line!=null&&firingLines.contains(line)||shafts.stream().anyMatch(v->v.arch().equals(back)))ductsIn.add(part.pos());
        }
        ductsIn.sort(BlockPos::compareTo);return List.copyOf(ductsIn);
    }
    static boolean takes(ServerLevel l,BlockPos p,BlockState s,Direction inlet){
        if(!(s.getBlock() instanceof KilnRecuperator)||s.getValue(IN)!=inlet||SignalLanes.held(l,p))return false;
        var graph=VoxelPlant.read(l,p);if(!graph.formed()||graph.core()==null||SignalLanes.held(l,graph.core()))return false;
        var c=ProcessBuffer.get(l,graph.core(),false);
        return c!=null&&FiringTower.geometry(c,graph).dampers().contains(p);
    }
    record Intake(BlockPos pos,BlockState gate,HeatBridgeBlock.Link bridge,int value){
        boolean pay(ServerLevel l){
            if(PowerCableBlock.loaded(l,pos)!=gate||!takes(l,pos,gate,gate.getValue(IN))||!ComparatorOutput.canNotify(l,bridge.pos())) return false;
            if(!bridge.begin(l,pos,gate.setValue(OPEN,true)))return false;
            l.scheduleTick(pos,gate.getBlock(),10);return true;
        }
        void notifyPaid(ServerLevel l){ComparatorOutput.update(l,bridge.pos(),bridge.state().getBlock());}
    }
    static @Nullable Intake offer(ServerLevel l,List<BlockPos> ports){
        for(var p:ports){var s=PowerCableBlock.loaded(l,p);
            if(s==null||!(s.getBlock() instanceof KilnRecuperator)||s.getValue(OPEN)||!takes(l,p,s,s.getValue(IN)))continue;
            var bridge=HeatBridgeBlock.kilnDamper(l,p,s.getValue(IN));if(bridge!=null)return new Intake(p,s,bridge,1);
        }return null;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var inlet=s.getValue(IN);
        if(!takes(l,p,s,inlet))return FiringTower.text("damper_closed");
        return FiringTower.text(HeatBridgeBlock.kilnDamper(l,p,inlet)!=null?"damper_ready":"damper_wait");
    }
}
