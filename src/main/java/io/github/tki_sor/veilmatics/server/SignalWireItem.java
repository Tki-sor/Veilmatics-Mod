package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;

/// Construction planners use the carrier shape; the item purchases a single wire.
public final class SignalWireItem extends BlockItem {
    public SignalWireItem(Item.Properties properties) { super(ContentRegistry.CONDUIT.get(),properties); }
    @Override public void registerBlocks(Map<Block,Item> byBlock, Item item) {}
    @Override public InteractionResult place(BlockPlaceContext context) {
        var player=context.getPlayer();
        if (player==null) return InteractionResult.FAIL;
        var level=context.getLevel();
        var pos=context.getClickedPos();
        var face=context.getClickedFace();
        var old=pos.relative(face.getOpposite());
        if (!Conduits.preview(level,old).isEmpty() || Conduits.canHost(level.getBlockState(old))) pos=old;
        if (!level.isClientSide() && (!(player instanceof ServerPlayer server)
                || !Conduits.lay(server,List.of(pos),LoomPart.Kind.SIGNAL,context.getNearestLookingDirection(),-1)))
            return InteractionResult.FAIL;
        return InteractionResult.SUCCESS;
    }
}
