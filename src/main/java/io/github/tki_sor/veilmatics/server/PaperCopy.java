package io.github.tki_sor.veilmatics.server;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// Never spend the last free slot twice or destroy a renamed sheet.
/// Both the cam press and the chart recorder use this one-for-one exchange.
final class PaperCopy {
    private PaperCopy() {}

    static boolean plain(ItemStack input) {
        return input.is(Items.PAPER) && input.getComponentsPatch().isEmpty();
    }

    // Prefer a singleton. A full backpack can still exchange its last sheet.
    static int sheet(Inventory inventory) {
        int fallback = -1;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            var paper = inventory.getItem(i);
            if (!plain(paper)) continue;
            if (paper.getCount() == 1) return i;
            if (fallback < 0) fallback = i;
        }
        return fallback;
    }

    static boolean issue(ServerPlayer worker, ItemStack copy) {
        var inventory = worker.getInventory();
        int slot = sheet(inventory);
        if (slot < 0 || copy.getCount() != 1) return false;
        var paper = inventory.getItem(slot);
        if (paper.getCount() == 1 && !worker.hasInfiniteMaterials()) inventory.setItem(slot, copy);
        else {
            int dest = inventory.getFreeSlot();
            if (dest < 0) return false;
            inventory.setItem(dest, copy);
            paper.consume(1, worker);
        }
        inventory.setChanged();
        return true;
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
