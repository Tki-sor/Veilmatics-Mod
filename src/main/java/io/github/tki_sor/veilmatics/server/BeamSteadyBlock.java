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

/// Tail support for an actual length of stock. Finished rails leave its rear rollers.
public final class BeamSteadyBlock extends VoxelPlantBlock {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    private static final java.util.Map<Direction,VoxelShape> OUTLINES=Shapes.rotateHorizontal(Shapes.or(
            box(1,0,1,15,3,15),box(3,3,3,13,11,13),box(1,10,2,4,16,14),box(12,10,2,15,16,14),box(4,9,5,12,13,12)));
    public BeamSteadyBlock(Properties p){super(p,"precision","beam_steady",false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a,b)||a.getValue(FACING)!=b.getValue(FACING);}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return OUTLINES.get(s.getValue(FACING));}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var view=VoxelPlant.read(l,p);
        if(view.formed()&&view.core()!=null){
            var batch=FormedBoring.spanFor(l,p,view);
            if(batch!=null)return Component.translatable("status.veilmatics.beam_steady.span",batch.length(),batch.capacity());
        }
        return Component.translatable("tooltip.veilmatics.item.beam_steady.set");
    }
}
