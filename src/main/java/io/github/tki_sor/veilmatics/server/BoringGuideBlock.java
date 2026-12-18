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

/// Each supported, aligned guide behind the tailstock contributes to the actual tool stroke.
public final class BoringGuideBlock extends VoxelPlantBlock {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    private static final java.util.Map<Direction,VoxelShape> OUTLINES=Shapes.rotateHorizontal(Shapes.or(
            box(1,0,0,15,3,16),box(3,3,3,13,10,12),box(4,9,1,12,15.7,15)));
    public BoringGuideBlock(Properties p){super(p,"precision","boring_guide",false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a,b)||a.getValue(FACING)!=b.getValue(FACING);}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return OUTLINES.get(s.getValue(FACING));}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        return Component.translatable("status.veilmatics.center_lathe.boring_guide");
    }
}
