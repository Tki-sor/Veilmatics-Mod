package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.DemandFeederEntity.Phase;
import io.github.tki_sor.veilmatics.server.DemandFeederEntity.Pull;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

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
            if (meter != null && meter.active(server)) floor = Math.max(floor, meter.floor(part));
        }
        return floor == 0 ? Integer.MAX_VALUE : Math.max(0, RestockGaugeEntity.count(source, part) - floor);
    }

    /// A sorter owns no buffer. Quote only what could be taken from the
    /// passing mixed belt, never another component from the same work order.
    /// An empty sample is used by the inspection tool to show the first gap.
    static Pull passing(ServerLevel level, SupplyLine line, Item part) {
        if (!(line.endpoint() instanceof FreightHubEntity hub)) return pick(level, line.endpoint(), part);
        for (var belt : line.traffic())
            if (belt.assemblyTarget() == null && belt.sampleTarget(level) == null) return Pull.STRAY;
        var next = hub.pickStock(level, part);
        return next == null ? Pull.IDLE : next;
    }

    static Pull pick(ServerLevel level, @Nullable BlockEntity end, Item part) {
        if (!(end instanceof BarrelBlockEntity bin) || !WorksCrateBlock.accepts(bin.getBlockState()))
            return Pull.IDLE;
        var at = bin.getBlockPos();
        if (FreightBay.find(level, at) != bin) return Pull.stopped(Phase.CLOSED);
        return request(level, at, bin, null, 0, part);
    }

    /// Subtract all the loose parts in one walk, regardless of sheet size.
    static boolean deduct(Container bin, Map<Item, Integer> gaps) {
        int left = gaps.size();
        for (int slot = 0; slot < bin.getContainerSize(); slot++) {
            var stack = bin.getItem(slot);
            if (stack.isEmpty() || !stack.isComponentsPatchEmpty()) continue;
            int gap = gaps.getOrDefault(stack.getItem(), 0);
            if (gap <= 0) continue;
            gap = Math.max(0, gap - stack.getCount());
            gaps.put(stack.getItem(), gap);
            if (gap == 0 && --left == 0) return true;
        }
        return left == 0;
    }

    static Pull request(ServerLevel level, BlockPos bay, Container bin, @Nullable Container source, int cursor, Item filter) {
        return request(level, bay, bin, source, cursor, filter, StockPass.DIRECT);
    }

    static Pull request(ServerLevel level, BlockPos bay, Container bin, @Nullable Container source, int cursor,
                        Item filter, StockPass pass) {
        var goals = new LinkedHashMap<Item, Integer>();
        boolean paused = false;
        for (var side : SIDES) {
            var meter = RestockGaugeEntity.at(level, bay, side);
            if (meter == null || filter != Items.AIR && meter.floor(filter) == 0) continue;
            if (!meter.active(level)) {
                paused = true;
                continue;
            }
            meter.request(goals, filter);
        }
        if (goals.isEmpty()) return paused ? Pull.stopped(Phase.HOLD) : Pull.IDLE;
        // A full shelf is the steady state of a supply line. Don't walk its
        // belts or ask the outbound manifest again until a piece is removed.
        if (deduct(bin, goals)) return Pull.READY;
        var arrivals = new AssemblyArrivals(bay);
        if (!arrivals.inspectBin(level)) return Pull.stopped(Phase.CLOSED);
        Pull fallback = Pull.READY;
        for (var row : goals.entrySet()) {
            var part = row.getKey();
            int shortfall = row.getValue() - arrivals.waiting(part);
            if (shortfall <= 0) {
                row.setValue(0);
                continue;
            }
            int room = arrivals.room(bin, part);
            if (room <= 0) {
                fallback = Pull.stopped(Phase.CLOSED);
                row.setValue(0);
            } else {
                if (source == null) return new Pull(Phase.SENT, -1, part, -1, null, bay, Math.min(shortfall, room));
                row.setValue(Math.min(shortfall, room));
                fallback = Pull.shortage(pass.input(part), -1);
            }
        }
        if (source == null || fallback == Pull.READY) return fallback;
        for (int n = 0; n < source.getContainerSize(); n++) {
            int slot = (cursor + n) % source.getContainerSize();
            var stock = source.getItem(slot);
            if (stock.isEmpty() || !stock.isComponentsPatchEmpty()) continue;
            // Reserve room for the result, but withdraw and protect the
            // original stock. A ready-made piece can also pass unchanged.
            int units = goals.getOrDefault(pass.offer(stock.getItem()), 0);
            if (units <= 0) continue;
            var owner = StockCarouselEntity.owner(source, slot);
            if (owner == bin) continue;
            units = Math.min(units, surplus(level, owner, stock.getItem()));
            if (units == 0) continue;
            return new Pull(Phase.SENT, slot, stock.getItem(), -1, null, bay, units);
        }
        return fallback;
    }
}
