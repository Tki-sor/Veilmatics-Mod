package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.DemandFeederEntity.Phase;
import io.github.tki_sor.veilmatics.server.DemandFeederEntity.Pull;
import java.util.LinkedHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

/// A call on a store, rather than a recipe. Each pull quotes real contents,
/// the final belts and the sealed upstream parcels in one server operation.
/// Targets are floors, not additive tickets, even on two faces of a bin.
final class RestockCall {
    private static final Direction[] SIDES = Direction.values();
    private RestockCall() {}

    static boolean installed(ServerLevel server, BlockPos bay) {
        for (var side : SIDES) if (RestockGaugeEntity.at(server, bay, side) != null) return true;
        return false;
    }

    /// Two bins both low on the same part must never pass the last pieces
    /// back and forth. Only drawing against another floor keeps a reserve;
    /// local consumers and direct crafting remain free to use their stock.
    static int surplus(ServerLevel server, Container source, Item part) {
        if (!(source instanceof BarrelBlockEntity box)) return Integer.MAX_VALUE;
        int floor = 0;
        for (var side : SIDES) {
            var meter = RestockGaugeEntity.at(server, box.getBlockPos(), side);
            if (meter != null && meter.item() == part && meter.active(server))
                floor = Math.max(floor, meter.goal());
        }
        return floor == 0 ? Integer.MAX_VALUE : Math.max(0, RestockGaugeEntity.count(source, part) - floor);
    }

    static Pull request(ServerLevel level, BlockPos bay, Container bin, Container source, int cursor, Item filter) {
        var goals = new LinkedHashMap<Item, Integer>();
        boolean paused = false;
        for (var side : SIDES) {
            var meter = RestockGaugeEntity.at(level, bay, side);
            if (meter == null || filter != Items.AIR && meter.item() != filter) continue;
            if (!meter.active(level)) {
                paused = true;
                continue;
            }
            goals.merge(meter.item(), meter.goal(), Math::max);
        }
        if (goals.isEmpty()) return paused ? Pull.stopped(Phase.HOLD) : Pull.IDLE;
        var arrivals = new AssemblyArrivals(bay);
        if (!arrivals.inspectBin(level)) return Pull.stopped(Phase.CLOSED);
        Pull fallback = Pull.READY;
        for (var row : goals.entrySet()) {
            var part = row.getKey();
            int shortfall = row.getValue() - RestockGaugeEntity.count(bin, part) - arrivals.waiting(part);
            if (shortfall <= 0) {
                row.setValue(0);
                continue;
            }
            int room = arrivals.room(bin, part);
            if (room <= 0) {
                fallback = Pull.stopped(Phase.CLOSED);
                row.setValue(0);
            } else {
                row.setValue(Math.min(Math.min(shortfall, room), surplus(level, source, part)));
                fallback = Pull.shortage(part, -1);
            }
        }
        if (fallback == Pull.READY) return fallback;
        for (int n = 0; n < source.getContainerSize(); n++) {
            int slot = (cursor + n) % source.getContainerSize();
            var stock = source.getItem(slot);
            if (stock.isEmpty() || !stock.isComponentsPatchEmpty()) continue;
            int units = goals.getOrDefault(stock.getItem(), 0);
            // A carousel flattens three containers, possibly this same bin.
            if (units <= 0 || holds(bin, stock)) continue;
            return new Pull(Phase.SENT, slot, stock.getItem(), -1, null, bay, units);
        }
        return fallback;
    }

    private static boolean holds(Container bin, ItemStack candidate) {
        for (int slot = 0; slot < bin.getContainerSize(); slot++) if (bin.getItem(slot) == candidate) return true;
        return false;
    }
}
