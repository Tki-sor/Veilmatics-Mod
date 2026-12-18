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
public final class ProfileStopBlock extends VoxelPlantBlock {
    public static final BooleanProperty INSET=BooleanProperty.create("inset");
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    private static final java.util.Map<Direction,VoxelShape> OUTLINES=Shapes.rotateHorizontal(Shapes.or(
            box(1,0,0,15,3,16),box(3,3,3,13,10,12),box(4,9,1,12,15.7,15)));
    public ProfileStopBlock(Properties p){super(p,"precision","copy_stop",false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(INSET,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING,INSET);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a,b)||a.getValue(FACING)!=b.getValue(FACING)||a.getValue(INSET)!=b.getValue(INSET);}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return OUTLINES.get(s.getValue(FACING));}
    @Override protected net.minecraft.world.InteractionResult useWithoutItem(BlockState st,Level level,BlockPos at,net.minecraft.world.entity.player.Player player,net.minecraft.world.phys.BlockHitResult hit){
        if(level instanceof ServerLevel sl&&player instanceof net.minecraft.server.level.ServerPlayer u&&MachinePorts.permitted(u,sl,at)){
            var next=st.cycle(INSET);sl.setBlockAndUpdate(at,next);VoxelPlant.changed(sl,at);
            u.sendOverlayMessage(Component.translatable("status.veilmatics.copy_stop."+(next.getValue(INSET)?"deep":"high")));
        }return net.minecraft.world.InteractionResult.SUCCESS;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        return Component.translatable("status.veilmatics.center_lathe.copy_stop");
    }
}
