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

    /// Prefer a fully spent pile when a packed inventory must make room
    /// for the folded strip. Only commit after all pages have been located.
    record Pick(int[] spent, int slot) {}

    static Pick find(Inventory inventory, int count, boolean creative) {
        int free = inventory.getFreeSlot();
        if (creative) return free < 0 || sheet(inventory) < 0 ? null : new Pick(new int[0], free);
        int[] spent = new int[Inventory.INVENTORY_SIZE];
        int left = count;
        if (free < 0) {
            for (int i = 0; i < spent.length; ++i) {
                var item = inventory.getItem(i);
                if (!plain(item) || item.getCount() > left) continue;
                free = i;
                spent[i] = item.getCount();
                left -= spent[i];
                break;
            }
        }
        if (free < 0) return null;
        for (int i = 0; i < spent.length && left > 0; i++) {
            if (i == free) continue;
            var item = inventory.getItem(i);
            if (!plain(item)) continue;
            spent[i] = Math.min(item.getCount(), left);
            left -= spent[i];
        }
        return left == 0 ? new Pick(spent, free) : null;
    }

    static boolean issueRun(ServerPlayer worker, DocketRun run) {
        var inventory = worker.getInventory();
        var pick = find(inventory, run.pages().size(), worker.hasInfiniteMaterials());
        if (pick == null) return false;
        var copy = run.folded();
        for (int i = 0; i < pick.spent.length; ++i) {
            if (pick.spent[i] > 0) inventory.getItem(i).shrink(pick.spent[i]);
        }
        inventory.setItem(pick.slot, copy);
        inventory.setChanged();
        return true;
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
