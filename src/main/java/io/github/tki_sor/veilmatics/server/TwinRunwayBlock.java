package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

/// A rolled girder carries two separate horizontal running plates. Each
/// belongs to the machining bay on its own side; they never cross.
public final class TwinRunwayBlock extends VoxelPlantBlock {
    public static final EnumProperty<Direction.Axis> AXIS=BlockStateProperties.HORIZONTAL_AXIS;
    private static final VoxelShape Z=Shapes.or(box(1,2,0,15,4,16),box(6,4,0,10,10,16),
            box(.7,10,0,15.3,11,16),box(2.6,11,0,5.4,11.5,16),box(10.6,11,0,13.4,11.5,16));
    private static final VoxelShape X=Shapes.rotateHorizontal(Z).get(Direction.EAST);
    public TwinRunwayBlock(Properties p){super(p,"precision","twin_runway",false);registerDefaultState(defaultBlockState().setValue(AXIS,Direction.Axis.Z));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(AXIS);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){
        var hit=c.getClickedFace();return defaultBlockState().setValue(AXIS,hit.getAxis().isHorizontal()?hit.getAxis():c.getHorizontalDirection().getAxis());
    }
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a,b)||a.getValue(AXIS)!=b.getValue(AXIS);}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(AXIS,r.rotate(Direction.fromAxisAndDirection(s.getValue(AXIS),Direction.AxisDirection.POSITIVE)).getAxis());}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return s.getValue(AXIS)==Direction.Axis.X?X:Z;}
}
