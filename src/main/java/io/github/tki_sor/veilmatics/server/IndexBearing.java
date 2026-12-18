package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.*;

/// Foundation-supported roller skate. The rotating metalwork above it is drawn
/// once by its owning table, not once per supporting block.
public final class IndexBearing extends VoxelPlantBlock {
    private static final VoxelShape SHAPE=Shapes.or(box(1,0,1,15,3,15),box(3,3,3,13,11.5,13),box(2,11.5,4,14,14,12));
    static final net.minecraft.world.level.block.state.properties.BooleanProperty SCREW=net.minecraft.world.level.block.state.properties.BooleanProperty.create("independent");
    public IndexBearing(Properties p){super(p,"precision",TurnWork.ROLE,false);registerDefaultState(defaultBlockState().setValue(SCREW,false));}
    @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<net.minecraft.world.level.block.Block,BlockState> b){super.createBlockStateDefinition(b);b.add(SCREW);}
    @Override protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state,net.minecraft.world.level.Level w,BlockPos p,net.minecraft.world.entity.player.Player player,net.minecraft.world.phys.BlockHitResult hit){
        if(!player.isShiftKeyDown()||!MachineHints.handsEmpty(player))return super.useWithoutItem(state,w,p,player,hit);
        if(w instanceof ServerLevel l){
            if(!(player instanceof net.minecraft.server.level.ServerPlayer who)||!MachinePorts.permitted(who,l,p))return net.minecraft.world.InteractionResult.FAIL;
            var next=state.cycle(SCREW);l.setBlockAndUpdate(p,next);VoxelPlant.changed(l,p);
            who.sendOverlayMessage(Component.translatable(next.getValue(SCREW)?"status.veilmatics.index_bearing.independent":"status.veilmatics.index_bearing.paired"));
        }
        return net.minecraft.world.InteractionResult.SUCCESS;
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos at,CollisionContext c){return SHAPE;}
    @Override public Component readStatus(ServerLevel l,BlockPos at,BlockState s){
        var shell=VoxelPlant.read(l,at);if(!shell.formed())return super.readStatus(l,at,s);
        var ring=FormedBoring.fittedRing(l,at,shell);
        if(ring!=null){if(ring.plan().skew().length==0)return Component.translatable("status.veilmatics.index_bearing.reach",ring.rx(),ring.rz());
            return Component.translatable("status.veilmatics.index_bearing.grip",ring.plan().axes().size()*2+ring.plan().singles().size(),Math.round(200*ring.plan().clearance())/100d);}
        if(shell.count(TurnWork.ROLE)>0)return Component.translatable("status.veilmatics.index_bearing.no_mate");
        return Component.translatable("tooltip.veilmatics.item.index_bearing.balance");
    }
}
