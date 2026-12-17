package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/// The existing central panel addresses the whole machine. A drawing read at a
/// feed drive addresses only that drive's physical territory. No extra menu or
/// global stock counter is involved.
abstract class MachiningControl extends VoxelPlantBlock {
    MachiningControl(Properties p,String family,String role,boolean core){super(p,family,role,core);}
    static InteractionResult file(ServerLevel l,BlockPos p,ServerPlayer actor,boolean repeat){
        if(!MachinePorts.permitted(actor,l,p)||actor.isSpectator()||!actor.mayBuild())return InteractionResult.FAIL;
        var st=l.getBlockState(p);
        if(!(st.getBlock() instanceof MachiningControl))return InteractionResult.PASS;
        var unit=ProcessBuffer.get(l,p,false);var paper=actor.getMainHandItem();
        if(unit==null||!paper.is(ContentRegistry.SITE_DOCKET.get()))return InteractionResult.PASS;
        if(paper.has(ContentRegistry.PRINT_RUN.get())){actor.sendOverlayMessage(Component.translatable("screen.veilmatics.kit.run.load"));return InteractionResult.SUCCESS;}
        var bill=paper.get(ContentRegistry.EQUIPMENT_BILL.get());
        if(bill==null)return InteractionResult.PASS;
        actor.sendOverlayMessage(MachiningOrder.mount(unit,bill,repeat));
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useItemOn(ItemStack held,BlockState state,Level l,BlockPos pos,Player who,InteractionHand hand,BlockHitResult hit){
        if(hand!=InteractionHand.MAIN_HAND||!held.is(ContentRegistry.SITE_DOCKET.get()))return InteractionResult.PASS;
        if(l instanceof ServerLevel server && who instanceof ServerPlayer operator)return file(server,pos,operator,who.isSecondaryUseActive());
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState st,Level l,BlockPos pos,Player player,BlockHitResult hit){
        if(player.isSecondaryUseActive()&&MachineHints.handsEmpty(player)){
            if(l instanceof ServerLevel server&&player instanceof ServerPlayer actor){
                if(!MachinePorts.permitted(actor,server,pos)||actor.isSpectator()||!actor.mayBuild())return InteractionResult.FAIL;
                var unit=ProcessBuffer.get(server,pos,false);
                if(unit!=null&&unit.machiningOrder!=null){unit.machiningOrder=null;MachiningOrder.changed(unit);actor.sendOverlayMessage(Component.translatable("status.veilmatics.mill_order.cleared"));return InteractionResult.SUCCESS;}
            }else return InteractionResult.SUCCESS;
        }
        return super.useWithoutItem(st,l,pos,player,hit);
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state){return true;}
    @Override protected int getAnalogOutputSignal(BlockState state,Level l,BlockPos p,Direction side){
        if(!(l instanceof ServerLevel server))return 0;
        var b=ProcessBuffer.get(server,p,false);return b!=null&&b.machiningOrder!=null?b.machiningOrder.comparator():0;
    }
}
