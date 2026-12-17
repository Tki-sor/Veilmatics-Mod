package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A second outlet of the actual ridge rotor, not an independent energy source.
public final class WindFootBlock extends VoxelPlantBlock implements PowerProbeItem.LocalReadout {
    private static final VoxelShape SHAPE = Shapes.or(box(0,0,0,16,3,16),box(1,3,1,15,12,15),box(3,12,3,13,16,13));
    public WindFootBlock(Properties p) {
        super(p,"wind","collector",true);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { super.createBlockStateDefinition(b); b.add(BlockStateProperties.HORIZONTAL_FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,c.getHorizontalDirection().getOpposite()); }
    @Override protected BlockState rotate(BlockState s, Rotation r) {return super.rotate(s,r).setValue(BlockStateProperties.HORIZONTAL_FACING,r.rotate(s.getValue(BlockStateProperties.HORIZONTAL_FACING)));}
    @Override protected BlockState mirror(BlockState s, Mirror m) {return super.mirror(s,m).setValue(BlockStateProperties.HORIZONTAL_FACING,m.mirror(s.getValue(BlockStateProperties.HORIZONTAL_FACING)));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c) {return SHAPE;}
    @Override protected void affectNeighborsAfterRemoval(BlockState s, ServerLevel l, BlockPos p, boolean moved) { super.affectNeighborsAfterRemoval(s,l,p,moved); MachinePorts.removed(l,p); }

    @Override protected boolean accepts(VoxelPlant.Snapshot shape) {
        if(shape.count("girder")==0)return false;
        for(var part:shape.parts().values()) if(part.state().getBlock() instanceof RidgeTurbineBlock
                && WindFarm.structural(shape.parts().get(part.pos().below())))return true;
        return false;
    }
    static boolean outlet(ServerLevel l,BlockPos p,BlockState s,Direction face) {
        return MachinePorts.resolved(l,p,MachinePorts.Role.POWER_OUT,s.getValue(BlockStateProperties.HORIZONTAL_FACING))==face
                && !l.hasNeighborSignal(p);
    }
    static boolean burst(ServerLevel l,BlockPos foot,BlockState s,Direction face,boolean commit) {
        if(!outlet(l,foot,s,face))return false;
        for(var top:WindFarm.heads(l,foot)) {
            if(!PowerCircuit.idle(l,top))continue;
            var state=l.getBlockState(top);
            var tap=MachinePorts.resolved(l,top,MachinePorts.Role.POWER_OUT,state.getValue(RidgeTurbineBlock.FACING));
            if(commit?RidgeTurbineBlock.draw(l,top,tap):RidgeTurbineBlock.canDraw(l,top,tap))return true;
        }
        return false;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player player,BlockHitResult hit) {
        if(player instanceof ServerPlayer viewer && MachinePortsMenu.open(viewer,p))return InteractionResult.SUCCESS;
        if(l instanceof ServerLevel server)player.sendOverlayMessage(readStatus(server,p,s));
        return InteractionResult.SUCCESS;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s) {
        if(l.hasNeighborSignal(p))return Component.translatable("status.veilmatics.ridge_turbine.paused");
        var heads=WindFarm.heads(l,p);
        if(heads.isEmpty())return Component.translatable("status.veilmatics.wind_foot.open");
        int ready=0;
        for(var head:heads)if(RidgeTurbineBlock.phase(l,head,l.getBlockState(head))==RidgeTurbineBlock.Phase.READY)ready++;
        return Component.translatable("status.veilmatics.wind_foot.line",ready,heads.size(),EngineeringUnits.power(PowerCircuit.actualW(l,p)));
    }
}
