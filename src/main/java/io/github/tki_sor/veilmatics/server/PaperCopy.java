package io.github.tki_sor.veilmatics.server;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// Never spend the last free slot twice or destroy a renamed sheet.
/// Both the cam press and the chart recorder use this one-for-one exchange.
final class PaperCopy {
    private PaperCopy() {}

    static boolean plain(ItemStack input) {
        return input.is(Items.PAPER) && input.getComponentsPatch().isEmpty();
    }

    static boolean issue(ServerPlayer actor, InteractionHand hand, ItemStack copy) {
        var input = actor.getItemInHand(hand);
        if (!plain(input) || input.isEmpty() || copy.getCount() != 1) return false;
        if (input.getCount() == 1 && !actor.hasInfiniteMaterials()) {
            actor.setItemInHand(hand, copy);
            return true;
        }
        var inventory = actor.getInventory();
        if ((inventory.getFreeSlot() == -1 && inventory.getSlotWithRemainingSpace(copy) == -1)
                || !actor.addItem(copy)) return false;
        input.consume(1, actor);
        return true;
    }
}
