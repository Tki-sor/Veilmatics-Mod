package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.DieDrumEntity.Phase;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/// An opted-in stock order observes ONE directly plugged warehouse. A visit
/// is good for at most one batch; the drum rotates over actual shortages
/// instead of repeating a long order while every later item runs out.
record StockSchedule(Direction side, Container bay) {
    record Turn(int index, int target, Phase phase, int filled) {}

    static @Nullable StockSchedule at(ServerLevel level, JigTableEntity table, @Nullable Direction expected) {
        var pos = table.getBlockPos();
        var side = MachinePorts.resolve(level, pos, table.getBlockState()).side(Role.PRODUCT);
        if (expected != null && side != expected) return null;
        var store = pos.relative(side);
        var bay = FreightBay.find(level, store);
        if (bay == null || !(bay instanceof PalletRackEntity || WorksCrateBlock.accepts(level.getBlockState(store))))
            return null;
        return new StockSchedule(side, bay);
    }

    boolean fits(KitDocketItem.Bill bill) {
        int slots = 0;
        for (var row : bill.rows()) {
            var sample = new ItemStack(row.item());
            if (!bay.canPlaceItem(0, sample)) return false;
            int stack = bay.getMaxStackSize(sample);
            if (stack <= 0) return false;
            slots += Math.ceilDiv(row.target(), stack);
        }
        return slots <= bay.getContainerSize();
    }

    int stored(Item item) {
        int count = 0;
        for (int i = 0; i < bay.getContainerSize(); i++) {
            var stack = bay.getItem(i);
            if (stack.is(item) && stack.isComponentsPatchEmpty()) count += stack.getCount();
        }
        return count;
    }

    /// Prefer a row that can actually run, even when an earlier row is
    /// starved. No stock reservation, drum motion or energy use on a miss.
    Turn next(ServerLevel server, JigTableEntity table, KitDocketItem.Bill bill, int cursor) {
        var rows = bill.rows();
        // A warehouse is visited once per poll, not once per product.
        // Only the twelve yes/no shutters leave the server.
        int[] stock = new int[rows.size()];
        int mask = 0;
        for (int slot = 0; slot < bay.getContainerSize(); slot++) {
            var stack = bay.getItem(slot);
            if (stack.isEmpty() || !stack.isComponentsPatchEmpty()) continue;
            for (int i = 0; i < rows.size(); i++) if (stack.is(rows.get(i).item())) {
                stock[i] += stack.getCount();
                if (stock[i] >= rows.get(i).target()) mask |= 1 << i;
                break;
            }
        }
        if (mask == (1 << rows.size()) - 1) return new Turn(cursor, 0, Phase.READY, mask);
        var bed = LocatorTableEntity.aheadOf(server, table);
        Turn blocked = null;
        for (int k = 0; k < rows.size(); k++) {
            int i = (cursor + k) % rows.size();
            KitOrder line = rows.get(i);
            Item item = line.item();
            int have = stock[i];
            if (have >= line.target()) continue;
            int room = FreightBay.capacity(bay, new ItemStack(item));
            Phase reason;
            if (room <= 0) reason = Phase.NO_ROOM;
            else if (Manufacturing.missing(server, item) != null) reason = Phase.RESEARCH;
            else {
                var pattern = table.drawing(server, item);
                boolean leftovers = table.product() == item && table.slide() > 0;
                if (pattern == null) reason = Phase.UNSUPPORTED;
                else if (!leftovers && bed != null && !bed.supplied(server, pattern)) reason = Phase.DRY;
                else {
                    int stroke = leftovers ? table.slide() : pattern.amount();
                    return new Turn(i, Math.min(line.target(), have + Math.min(room, stroke)), Phase.WORK, mask);
                }
            }
            if (blocked == null) blocked = new Turn(i, 0, reason, mask);
        }
        return blocked == null ? new Turn(cursor, 0, Phase.READY, mask) : blocked;
    }
}
