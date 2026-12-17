package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/// Exchanges a full, real high-temperature bridge for one dose of stored
/// light. This is a deliberately lossy alternate supply, not another roof.
public final class LunarHeatReceiverBlock extends VoxelPlantBlock {
    static final String ROLE="hot_cheek";
    public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
    public static final BooleanProperty LIT=BlockStateProperties.LIT;

    public LunarHeatReceiverBlock(Properties p){
        super(p,LunariumPart.FAMILY,ROLE,false);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(LIT,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        super.createBlockStateDefinition(b);b.add(FACING,LIT);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getClickedFace());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(LIT,false),b.setValue(LIT,false));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(LIT,false);}
    @Override protected LayoutPort layoutPort(BlockState s){
        return new LayoutPort(s.getValue(FACING),Component.translatable("status.veilmatics.lunarium.heat_in"));
    }
    static boolean takes(ServerLevel level,BlockPos pos,BlockState state,Direction inlet){
        if(!(state.getBlock() instanceof LunarHeatReceiverBlock)||state.getValue(FACING)!=inlet||SignalLanes.held(level,pos))return false;
        var body=VoxelPlant.read(level,pos);
        var p=body.parts().get(pos);
        return body.formed() && p!=null && p.exposed(inlet) && !SignalLanes.held(level,body.core());
    }
    static boolean accept(ServerLevel level,VoxelPlant.Part part){
        var p=part.pos();var s=PowerCableBlock.loaded(level,p);
        if(s==null||!(s.getBlock() instanceof LunarHeatReceiverBlock receiver))return false;
        var face=s.getValue(FACING);
        if(!part.exposed(face)||!takes(level,p,s,face))return false;
        var bridge=HeatBridgeBlock.lunarHeat(level,p,face);
        if(bridge==null || !bridge.begin(level,p,s.setValue(LIT,true)))return false;
        if(!level.getBlockTicks().hasScheduledTick(p,receiver))level.scheduleTick(p,receiver,12);
        level.updateNeighbourForOutputSignal(bridge.pos(),bridge.state().getBlock());
        return true;
    }
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
        if(s.getValue(LIT))l.setBlock(p,s.setValue(LIT,false),UPDATE_CLIENTS);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var body=VoxelPlant.read(l,p);
        if(!body.formed())return body.message();
        var side=s.getValue(FACING);
        if(!takes(l,p,s,side))return Component.translatable("status.veilmatics.lunarium.heat_closed");
        int heat=HeatBridgeBlock.lunarHeatLevel(l,p,side);
        return Component.translatable(heat<0?"status.veilmatics.lunarium.heat_only":"status.veilmatics.lunarium.heat_ready",
                Math.max(0,heat),HeatBridgeBlock.CAPACITY);
    }
}
