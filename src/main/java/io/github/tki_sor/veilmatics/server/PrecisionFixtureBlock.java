package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/// Only a physical work bed retains paid cutting energy; copying shell pieces copies no work.
public class PrecisionFixtureBlock extends VoxelPlantBlock implements ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public PrecisionFixtureBlock(Properties p){this(p,false);}
    public PrecisionFixtureBlock(Properties p,boolean rotary){this(p,rotary?"rotary_fixture":"fixture");}
    public PrecisionFixtureBlock(Properties p,String seat){super(p,"precision",seat,false);}
    @Override protected boolean hasAnalogOutputSignal(BlockState s){return role().equals("rotary_fixture");}
    @Override protected int getAnalogOutputSignal(BlockState s,net.minecraft.world.level.Level w,BlockPos p,net.minecraft.core.Direction d){
        if(!(w instanceof ServerLevel l))return 0;var b=ProcessBuffer.get(l,p,false);return b==null?0:RimExchange.indication(b);
    }
    @Override protected net.minecraft.world.InteractionResult useItemOn(net.minecraft.world.item.ItemStack stack,BlockState s,
            net.minecraft.world.level.Level w,BlockPos p,net.minecraft.world.entity.player.Player who,net.minecraft.world.InteractionHand hand,net.minecraft.world.phys.BlockHitResult hit){
        if(!who.isShiftKeyDown()&&role().equals("rotary_fixture")&&RimHandling.paid(stack)>=0){
            if(w instanceof ServerLevel l&&who instanceof net.minecraft.server.level.ServerPlayer actor&&MachinePorts.permitted(actor,l,p)){
                if(RimHandling.mount(l,p,stack,actor))return net.minecraft.world.InteractionResult.SUCCESS;
                actor.sendOverlayMessage(Component.translatable("status.veilmatics.index_bearing.no_room"));return net.minecraft.world.InteractionResult.FAIL;
            }
            return net.minecraft.world.InteractionResult.SUCCESS;
        }
        return super.useItemOn(stack,s,w,p,who,hand,hit);
    }
    @Override protected net.minecraft.world.InteractionResult useWithoutItem(BlockState s,net.minecraft.world.level.Level world,BlockPos pos,
            net.minecraft.world.entity.player.Player player,net.minecraft.world.phys.BlockHitResult hit){
        if(player.isShiftKeyDown() && MachineHints.handsEmpty(player) && player instanceof net.minecraft.server.level.ServerPlayer actor
                && world instanceof ServerLevel l && MachinePorts.permitted(actor,l,pos)){
            var held=ProcessBuffer.get(l,pos,false);
            boolean loaded=held!=null&&held.turn!=null&&held.turn.hasRing;
            boolean template=held!=null&&held.drillPath!=null,indexed=held!=null&&held.turn!=null&&held.turn.engaged();
            if(held!=null&&held.unchuck(l)){actor.sendOverlayMessage(Component.translatable(loaded?"status.veilmatics.index_bearing.released_ring":indexed?"status.veilmatics.index_bearing.released":template?"status.veilmatics.drill_jig.released":"status.veilmatics.beam_steady.released"));
                return net.minecraft.world.InteractionResult.SUCCESS;}
        }
        return super.useWithoutItem(s,world,pos,player,hit);
    }
    @Override protected void plantChanged(ServerLevel level,BlockPos pos,VoxelPlant.Snapshot snapshot){
        super.plantChanged(level,pos,snapshot);
        if(!snapshot.formed()&&role().equals("rotary_fixture")){
            var b=ProcessBuffer.get(level,pos,false);if(b!=null&&b.turn!=null)b.turn.shape(b,null);
        }
    }
    @Override public int tankCapacity(){return 0;}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var b=ProcessBuffer.get(l,p,false);
        int job=b==null?0:b.machiningJob;
        if(b!=null&&job==FormedBoring.BEAM&&b.beamCount>0)
            return Component.translatable("status.veilmatics.beam_steady.cutting",b.beamCount,b.joules()*100/BeamRun.budget(b.beamCount));
        int percent=b==null?0:b.joules()*100/FormedBoring.cost(job);
        boolean restore=b!=null && (b.recipe()==4 || b.recipe()==8 || b.recipe()==12 || b.recipe()==16 || b.recipe()==32 || b.recipe()==36);
        if(DrillGrid.isJob(job))return Component.translatable(restore?"status.veilmatics.drill_jig.restore":"status.veilmatics.drill_jig.progress",percent);
        if(TurnWork.job(job)){
            var work=ProcessBuffer.get(l,p,false);var obstacle=work==null||work.turn==null?null:work.turn.blocked();
            if(obstacle!=null)return Component.translatable("status.veilmatics.index_bearing.blocked",obstacle.getX(),obstacle.getY(),obstacle.getZ());
            return Component.translatable("status.veilmatics.index_bearing.work",percent);
        }
        if(job==FormedBoring.PALLET_BORE||job==FormedBoring.PALLET_LINE)
            return Component.translatable(job==FormedBoring.PALLET_BORE?"status.veilmatics.pallet_changer.bore":"status.veilmatics.pallet_changer.line",percent);
        if(role().equals("pipe_vise"))return Component.translatable("status.veilmatics.pipe_vise.work",percent);
        if(job==FormedBoring.PUMP)return Component.translatable(restore?"status.veilmatics.rotary_fixture.restore":"status.veilmatics.rotary_fixture.work",percent);
        if(restore)return Component.translatable(job==FormedBoring.DIE?"status.veilmatics.workholding_bed.restore_mill":"status.veilmatics.workholding_bed.restore_bore");
        return Component.translatable(job==FormedBoring.DIE?"status.veilmatics.workholding_bed.milling":"status.veilmatics.workholding_bed.cut",percent);
    }
}
