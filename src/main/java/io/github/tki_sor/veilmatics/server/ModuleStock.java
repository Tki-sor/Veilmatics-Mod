package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ModuleNet.Material;
import io.github.tki_sor.veilmatics.server.ModuleRule.Cost;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/// A quote on ordinary, unmodified parts in the player's pack and hotbar.
/// Only a drawing with explicit case access may use a previously packed
/// construction kit. No armour, offhand, external stock or generic container.
public final class ModuleStock {
    record Row(Item item, int needed, int held, int fromCases) {
        Material material() { return new Material(Item.getId(item), needed, held, fromCases); }
    }
    private record Take(int slot, Item item, int count) {}
    /// Immutable and server-only. No inventory object is retained by a quote.
    record CaseUse(int slot, List<KitOrder> before, SiteCaseItem.@Nullable Contents after) {}

    final List<Row> rows;
    final boolean infinite;
    final int missing;
    final List<CaseUse> cases;
    private final List<Take> withdrawals;
    private final List<Cost> bill;

    ModuleStock(ServerPlayer worker, List<Cost> bill) {
        this(worker, bill, false);
    }

    ModuleStock(ServerPlayer worker, List<Cost> bill, boolean allowCases) {
        this(worker.getInventory(), bill, worker.hasInfiniteMaterials(), allowCases);
    }

    /// Inventory-only preview for the equipment list. This does not issue
    /// a permit. The server independently quotes and later verifies the case.
    public static List<Material> preview(Inventory inventory, List<Material> order) {
        var cost = order.stream().map(p -> new Cost(Item.byId(p.item()), p.count())).toList();
        return new ModuleStock(inventory, cost, false, true).rows.stream().map(Row::material).toList();
    }

    private ModuleStock(Inventory pack, List<Cost> bill, boolean infinite, boolean allowCases) {
        this.bill = List.copyOf(bill);
        this.infinite = infinite;
        var needs = new IdentityHashMap<Item, Integer>();
        for (var row : bill) needs.merge(row.item(), row.count(), Math::addExact);
        var held = new IdentityHashMap<Item, Integer>();
        var take = new ArrayList<Take>();
        for (int pass = 0; pass < Inventory.INVENTORY_SIZE; pass++) {
            int slot = slot(pass);
            var stack = pack.getItem(slot);
            var item = stack.getItem();
            if (!needs.containsKey(item) || !plain(stack, item)) continue;
            int count = Math.min(needs.get(item), stack.getCount());
            if (count > 0 && !infinite) take.add(new Take(slot, item, count));
            needs.put(item, needs.get(item) - count);
            held.merge(item, stack.getCount(), Math::addExact);
        }
        withdrawals = List.copyOf(take);

        // Consume loose units first, including the hotbar, before unsealing
        // any kit. Never turn the remaining unrelated parts into a loose stack.
        var packed = new IdentityHashMap<Item, Integer>();
        var kits = new ArrayList<CaseUse>();
        if (allowCases && !infinite && !needs.containsKey(ContentRegistry.SITE_CASE.get())) {
            for (int pass = 0; pass < Inventory.INVENTORY_SIZE; pass++) {
                int slot = slot(pass);
                var box = pack.getItem(slot);
                if (!box.is(ContentRegistry.SITE_CASE.get())) continue;
                var prior = SiteCaseItem.rows(box);
                if (prior.isEmpty()) continue;
                var remaining = new ArrayList<KitOrder>(prior.size());
                boolean used = false;
                for (var entry : prior) {
                    var item = entry.item();
                    int needed = needs.getOrDefault(item, 0);
                    int amount = Math.min(needed, entry.target());
                    if (amount > 0) {
                        used = true;
                        needs.put(item, needed - amount);
                        held.merge(item, amount, Math::addExact);
                        packed.merge(item, amount, Math::addExact);
                    }
                    if (amount < entry.target()) remaining.add(new KitOrder(item, entry.target() - amount));
                }
                if (used) kits.add(new CaseUse(slot, prior, remaining.isEmpty() ? null
                        : new SiteCaseItem.Contents(new KitDocketItem.Bill(remaining))));
            }
        }
        cases = List.copyOf(kits);
        missing = infinite ? 0 : needs.values().stream().mapToInt(Integer::intValue).sum();
        rows = bill.stream().map(p -> new Row(p.item(), p.count(), held.getOrDefault(p.item(), 0),
                packed.getOrDefault(p.item(), 0))).toList();
    }

    private static int slot(int pass) {
        return (pass + Inventory.getSelectionSize()) % Inventory.INVENTORY_SIZE;
    }

    private static boolean plain(ItemStack stack, Item item) {
        return !stack.isEmpty() && stack.is(item) && ItemStack.isSameItemSameComponents(stack, item.getDefaultInstance());
    }

    /// Check all withdrawals after placement event handlers. A new loose
    /// delivery can reduce a sealed debit too, so quote it again before pay.
    boolean pay(ServerPlayer worker) {
        if (missing > 0 || infinite != worker.hasInfiniteMaterials()) return false;
        var pack = worker.getInventory();
        if (!cases.isEmpty() && !new ModuleStock(worker, bill, true).cases.equals(cases)) return false;
        for (var row : withdrawals) {
            var stack = pack.getItem(row.slot);
            if (!plain(stack, row.item) || stack.getCount() < row.count) return false;
        }
        for (var row : withdrawals) pack.removeItem(row.slot, row.count);
        for (var use : cases) {
            var box = pack.getItem(use.slot);
            if (use.after == null) box.remove(ContentRegistry.CASE_PARTS.get());
            else box.set(ContentRegistry.CASE_PARTS.get(), use.after);
        }
        if (!withdrawals.isEmpty() || !cases.isEmpty()) pack.setChanged();
        return true;
    }
}
