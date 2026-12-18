package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.ROTARY_FIXTURE;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;

/// One physical forging belongs either to its supply, a block fixture or a player.
/// Transferring a blank carries cutting work, never motor credit, spindle angle or
/// the original source inventory. A fresh table must locate the cutter on its own.
final class RimHandling{
    static final String DATA="veilmatics:ring_spindle_work";
    static ItemStack piece(int energy){
        if(TurnWork.forgedRing()==Items.AIR)return ItemStack.EMPTY;
        int paid=Math.clamp(energy,0,TurnWork.RIM_WORK);
        var piece=new ItemStack(TurnWork.forgedRing());
        if(paid>0){
            CustomData.update(DataComponents.CUSTOM_DATA,piece,n->n.putInt(DATA,paid));
            piece.set(DataComponents.LORE,new ItemLore(List.of(
                Component.translatable("status.veilmatics.index_bearing.rim_stock",24*paid/TurnWork.RIM_WORK,paid),
                Component.translatable("status.veilmatics.index_bearing.remount"))));
        }
        return piece;
    }
    static int paid(ItemStack stack){
        if(stack.isEmpty()||!stack.is(TurnWork.forgedRing()))return -1;
        if(stack.isComponentsPatchEmpty())return 0;
        var data=stack.get(DataComponents.CUSTOM_DATA);if(data==null)return -1;
        int value=data.copyTag().getIntOr(DATA,-1);
        return value>0&&value<=TurnWork.RIM_WORK&&ItemStack.isSameItemSameComponents(stack,piece(value))?value:-1;
    }
    static boolean clamped(ServerLevel l,BlockPos at){var bed=ProcessBuffer.get(l,at,false);return bed!=null&&bed.turn!=null&&bed.turn.hasRing;}
    static boolean mount(ServerLevel l,BlockPos p,ItemStack source,Player owner){
        int paid=paid(source);if(paid<0||!l.getBlockState(p).is(ROTARY_FIXTURE.get()))return false;
        var s=VoxelPlant.read(l,p);if(!s.formed())return false;
        var ring=TurnWork.Ring.fit(s,p);if(ring==null||!ring.fits(FormedBoring.WHEEL_RIM))return false;
        var bed=ProcessBuffer.get(l,p,false);if(bed==null||bed.joules()>0||bed.beamCount>0||bed.drillPath!=null||bed.turn!=null&&(bed.turn.engaged()||bed.turn.hasRing))return false;
        var table=bed.turningTable();table.shape(bed,ring);table.lock(ring);table.hasRing=true;
        bed.machiningJob=FormedBoring.WHEEL_RIM;source.consume(1,owner);bed.store(paid);bed.setChanged();bed.portalChanged();return true;
    }
    private RimHandling(){}
}
