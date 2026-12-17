package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

/// A paired open rail. The casing may touch in other directions, but only end-to-end ways carry a tool.
public final class TraverseWayBlock extends VoxelPlantBlock implements ProcessBuffer.Host, TraverseTrack {
    public static final EnumProperty<Direction.Axis> AXIS=BlockStateProperties.AXIS;
    public TraverseWayBlock(Properties p){super(p,"precision","traverse",false);registerDefaultState(defaultBlockState().setValue(AXIS,Direction.Axis.X));}
    @Override public boolean leads(BlockState st,Direction face){return st.getValue(AXIS)==face.getAxis();}
    @Override public int tankCapacity(){return 0;}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(AXIS);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(AXIS,c.getClickedFace().getAxis());}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a,b)||a.getValue(AXIS)!=b.getValue(AXIS);}
    @Override protected BlockState rotate(BlockState state,Rotation r){
        var axis=state.getValue(AXIS);return super.rotate(state,r).setValue(AXIS,r.rotate(Direction.fromAxisAndDirection(axis,Direction.AxisDirection.POSITIVE)).getAxis());
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
        return switch(s.getValue(AXIS)){
            case X->Block.box(0,3,2,16,10,14);case Z->Block.box(2,3,0,14,10,16);case Y->Block.box(3,0,2,10,16,14);};
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var b=ProcessBuffer.get(l,p,false);return FormedBoring.guideStatus(l,p,Component.translatable(b!=null&&b.toolCar!=null?"status.veilmatics.traverse_way.car":"status.veilmatics.traverse_way.track"));
    }
}
