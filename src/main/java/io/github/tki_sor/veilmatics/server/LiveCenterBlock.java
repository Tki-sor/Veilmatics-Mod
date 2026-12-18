package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

/// Faces the opposing spindle. The empty bay carries the chucked stock, not another machine block.
public final class LiveCenterBlock extends VoxelPlantBlock {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    private static final java.util.Map<Direction,VoxelShape> OUTLINES=Shapes.rotateHorizontal(Shapes.or(
            box(2,0,1,14,4,15),box(3,4,4,13,14.8,14),box(6,11,1,10,15,5)));
    public LiveCenterBlock(Properties p){super(p,"precision","live_center",false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a,b)||a.getValue(FACING)!=b.getValue(FACING);}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return OUTLINES.get(s.getValue(FACING));}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        return Component.translatable("status.veilmatics.center_lathe.live_center");
    }
}
