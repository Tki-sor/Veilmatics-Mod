package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.*;
import org.jspecify.annotations.Nullable;

/// The single physical finished article under a travelling head. This slot is
/// part of the same material transaction as the worktable debits, not a
/// prediction of stock available at the far end of the rails.
final class PortalTray extends SimpleContainer {
    final ProcessBuffer body;
    PortalTray(ProcessBuffer body){super(1);this.body=body;}
    @Override public int getMaxStackSize(){return 1;}
    @Override public void setChanged(){super.setChanged();body.portalChanged();}
    private static final class Products{
        static final List<Item> ALL=List.of(PRECISION_BEARING.get(),FORMING_DIE_ITEM.get(),VESSEL_IMPELLER_ITEM.get(),FOUNDRY_TUYERE_ITEM.get(),LOADED_BEARING_PALLET.get(),BORE_EXCHANGER_ITEM.get(),SHORE_INTAKE_ITEM.get(),ENGINE_CRANK_THROW_ITEM.get(),TurnWork.emitter(),BULL_WHEEL_ITEM.get());
    }
    static @Nullable Item item(int code){return code>0&&code<=Products.ALL.size()?safe(Products.ALL.get(code-1)):null;}
    private static @Nullable Item safe(Item result){return result==net.minecraft.world.item.Items.AIR?null:result;}
    int visible(){var s=getItem(0);return s.isEmpty()?0:Products.ALL.indexOf(s.getItem())+1;}
    static @Nullable PortalTray from(ProcessBuffer body,ValueInput in){
        var item=item(in.getIntOr("portal_workpiece",0));if(item==null)return null;
        var tray=new PortalTray(body);tray.getItems().set(0,item.getDefaultInstance());return tray;
    }
    void drop(ServerLevel l,BlockPos fallback){
        var actual=removeItemNoUpdate(0);if(actual.isEmpty())return;
        var coord=body.portal();var state=body.getBlockState();
        if(coord!=null&&state.hasProperty(PortalMillBlock.FACING)){
            var side=state.getValue(PortalMillBlock.FACING);var head=fallback.relative(side,coord.x()).relative(side.getClockWise(),coord.z());
            if(l.isLoaded(head))fallback=head;}
        Block.popResource(l,fallback,actual);
    }
}
