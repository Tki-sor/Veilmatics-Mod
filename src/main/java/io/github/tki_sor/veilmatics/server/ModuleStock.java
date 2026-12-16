package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ModuleRule.Cost;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/// A quote on ordinary, unmodified parts in the player's pack and hotbar.
/// No armour, offhand, open UI target, neighbour or nested container is drawn.
final class ModuleStock {
    record Row(Item item, int needed, int held) {}
    private record Take(int slot, Item item, int count) {}

    final List<Row> rows;
    final boolean infinite;
    final int missing;
    private final List<Take> withdrawals;

    ModuleStock(ServerPlayer worker, List<Cost> bill) {
        var needs = new IdentityHashMap<Item, Integer>();
        for (var row : bill) needs.merge(row.item(), row.count(), Math::addExact);
        var held = new IdentityHashMap<Item, Integer>();
        var take = new ArrayList<Take>();
        var pack = worker.getInventory();
        infinite = worker.hasInfiniteMaterials();
        for (int pass = 0; pass < 36; pass++) {
            int slot = (pass + 9) % 36; // leave the hotbar alone where possible
            var stack = pack.getItem(slot);
            var item = stack.getItem();
            if (!needs.containsKey(item) || !plain(stack, item)) continue;
            int count = Math.min(needs.get(item), stack.getCount());
            if (count > 0 && !infinite) take.add(new Take(slot, item, count));
            needs.put(item, needs.get(item) - count);
            held.merge(item, stack.getCount(), Math::addExact);
        }
        withdrawals = List.copyOf(take);
        missing = infinite ? 0 : needs.values().stream().mapToInt(Integer::intValue).sum();
        rows = bill.stream().map(p -> new Row(p.item(), p.count(), held.getOrDefault(p.item(), 0))).toList();
    }

    private static boolean plain(ItemStack stack, Item item) {
        return !stack.isEmpty() && stack.is(item) && ItemStack.isSameItemSameComponents(stack, item.getDefaultInstance());
    }

    /// Recheck every affected slot after external placement-event handlers
    /// have returned, then withdraw together on the server's main thread.
    boolean pay(ServerPlayer worker) {
        if (missing > 0 || infinite != worker.hasInfiniteMaterials()) return false;
        var pack = worker.getInventory();
        for (var row : withdrawals) {
            var stack = pack.getItem(row.slot);
            if (!plain(stack, row.item) || stack.getCount() < row.count) return false;
        }
        for (var row : withdrawals) pack.removeItem(row.slot, row.count);
        if (!withdrawals.isEmpty()) pack.setChanged();
        return true;
    }
}
