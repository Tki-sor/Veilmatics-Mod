package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.DieDrumEntity.Phase;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// An opted-in stock order observes ONE directly plugged warehouse. A visit
/// is good for at most one batch; the drum rotates over actual shortages
/// instead of repeating a long order while every later item runs out.
record StockSchedule(Direction side, Container bay) {
    /// Keep just one actionable shortage, not a screen full of recipe
    /// permutations. Prefer the route that already has more of its parts.
    record Gap(Phase phase, Item part, int units, int score) {
        Gap(Phase phase) { this(phase, Items.AIR, 0, 0); }

        static Gap shortage(JigPattern die, PickSheet.Ticket ticket, Item part, int count) {
            if (part == Items.AIR) return new Gap(Phase.UNSUPPORTED);
            int missing = 0, total = 0;
            for (int slot = 0; slot < PickSheet.AREA; slot++) {
                if (die.empty(slot)) continue;
                total++;
                if ((ticket.missing() & 1 << slot) == 0) continue;
                missing++;
                if (ticket.icons()[slot] == part && die.interchangeable(slot)) return new Gap(Phase.DRY);
            }
            return new Gap(Phase.DRY, part, count, 1 + 100 * (total - missing) / total);
        }

        static Gap first(JigPattern die, PickSheet.Ticket ticket) {
            var item = ticket.icons()[Integer.numberOfTrailingZeros(ticket.missing())];
            int count = 0;
            for (int i = 0; i < PickSheet.AREA; ++i) {
                if ((ticket.missing() & 1 << i) != 0 && ticket.icons()[i] == item) count++;
            }
            return shortage(die, ticket, item, count);
        }
    }

    @FunctionalInterface interface Probe {
        @Nullable Gap missing(JigPattern pattern);
    }

    record Turn(int index, int target, Phase phase, int filled, @Nullable JigPattern change, @Nullable Gap gap) {
        Turn(int index, int target, Phase phase, int filled) { this(index, target, phase, filled, null, null); }
    }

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

    /// Use the same count for a feeder asking about stock and the drum
    /// selecting its next drawing. A partially filled row is still open.
    private int survey(List<KitOrder> rows, int[] stock) {
        // A warehouse is visited once per poll, not once per product.
        // Only the twelve yes/no shutters leave the server.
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
        return mask;
    }

    /// A supplier of one component can still help the second workshop
    /// order when the first is waiting on a different mine or material.
    /// This does not authorize a swap: only the drum may select a die.
    List<KitOrder> requests(ServerLevel server, KitDocketItem.Bill bill, int cursor, @Nullable ReturnLoop loop) {
        var rows = bill.rows();
        int mask = survey(rows, new int[rows.size()]);
        var open = new ArrayList<KitOrder>(rows.size());
        for (int k = 0; k < rows.size(); k++) {
            int i = (cursor + k) % rows.size();
            if ((mask & 1 << i) != 0) continue;
            var part = rows.get(i).item();
            if (loop != null && loop.returning(part)) continue;
            if (Manufacturing.missing(server, part) == null && FreightBay.capacity(bay, part.getDefaultInstance()) > 0)
                open.add(rows.get(i));
        }
        return open;
    }

    /// Prefer a row that can actually run, even when an earlier row is
    /// starved. No stock reservation, drum motion or energy use on a miss.
    Turn next(ServerLevel server, JigTableEntity table, KitDocketItem.Bill bill, int cursor, @Nullable ReturnLoop loop) {
        var rows = bill.rows();
        int[] stock = new int[rows.size()];
        int mask = survey(rows, stock);
        if (mask == (1 << rows.size()) - 1) return new Turn(cursor, 0, Phase.READY, mask);
        var bed = LocatorTableEntity.aheadOf(server, table);
        var stocked = bed == null ? null : bed.available(server);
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
            else if (loop != null && loop.returning(item)) reason = Phase.RETURNING;
            else if (Manufacturing.missing(server, item) != null) reason = Phase.RESEARCH;
            else {
                var pattern = line.tool() == 0 ? table.drawing(server, item) : DieMark.resolve(server, line);
                boolean leftovers = table.product() == item && table.slide() > 0
                        && (line.tool() == 0 || pattern != null && table.holds(pattern));
                if (pattern == null) reason = Phase.UNSUPPORTED;
                else {
                    JigPattern change = null;
                    Gap gap = leftovers || stocked == null ? null : stocked.missing(pattern);
                    if (gap != null) {
                        // Only a standing stock order may select another die.
                        // A belt-fed or manually stocked bed has no survey.
                        if (line.tool() == 0 && (gap.phase() == Phase.DRY || gap.phase() == Phase.SHELF)) {
                            for (var candidate : table.alternatives(server, item)) {
                                var other = stocked.missing(candidate);
                                if (other == null) {
                                    change = candidate;
                                    break;
                                }
                                if (other.score() > gap.score()) gap = other;
                            }
                        }
                        if (change == null) {
                            if (blocked == null || gap.phase() == Phase.DRY && blocked.phase() != Phase.DRY)
                                blocked = new Turn(i, 0, gap.phase(), mask, null, gap);
                            continue;
                        }
                        pattern = change;
                    }
                    int stroke = leftovers ? table.slide() : pattern.amount();
                    int target = Math.min(line.target(), have + Math.min(room, stroke));
                    return new Turn(i, target, Phase.WORK, mask, change, null);
                }
            }
            if (blocked == null) blocked = new Turn(i, 0, reason, mask);
        }
        return blocked == null ? new Turn(cursor, 0, Phase.READY, mask) : blocked;
    }
}
