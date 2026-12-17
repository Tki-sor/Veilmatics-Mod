package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.DemandFeederEntity.Phase;
import io.github.tki_sor.veilmatics.server.DemandFeederEntity.Pull;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

/// A belt ending at a store under a gripper supplies that bridge, rather
/// than filling the store indiscriminately. The bridge is still the only
/// device that commits a kit. No pickup, power draw or booking here.
final class AssemblyCall {
    private AssemblyCall() {}

    static boolean sink(ServerLevel level, @Nullable BlockEntity end) {
        if (!(end instanceof BarrelBlockEntity) || !WorksCrateBlock.accepts(end.getBlockState())) return false;
        var grip = PowerCableBlock.loaded(level, end.getBlockPos().above());
        return grip != null && KitTrussBlock.pickup(grip) || RestockCall.installed(level, end.getBlockPos());
    }

    static Pull request(ServerLevel level, SupplyLine line, List<ItemStack> traffic, int depth,
                        Container source, int cursor) {
        return request(level, line, traffic, depth, source, cursor, Items.AIR);
    }

    static Pull request(ServerLevel level, SupplyLine line, List<ItemStack> traffic, int depth,
                        Container source, int cursor, Item filter) {
        var end = line.endpoint();
        if (end == null || !sink(level, end)) return Pull.stopped(Phase.LINE);
        if (traffic.size() >= depth) return Pull.READY;
        var bay = end.getBlockPos();
        var bin = FreightBay.find(level, bay);
        if (bin == null || bin == source || bin != end) return Pull.stopped(Phase.CLOSED);
        var grip = PowerCableBlock.loaded(level, bay.above());
        if (grip == null || !KitTrussBlock.pickup(grip))
            return RestockCall.request(level, bay, bin, source, cursor, filter, line.pass());
        // A stock gauge is its own order source, not an extension of a
        // gripper. A stopped bridge must not turn off an independent bin.
        var craft = KitReach.live(level, bay)
                ? recipe(level, bay, bin, source, cursor, filter, line.pass()) : Pull.stopped(Phase.HOLD);
        if (craft.callTarget() != null || !RestockCall.installed(level, bay)) return craft;
        var reserve = RestockCall.request(level, bay, bin, source, cursor, filter, line.pass());
        return reserve.callTarget() != null || craft == Pull.IDLE || craft == Pull.READY ? reserve : craft;
    }

    private static Pull recipe(ServerLevel level, BlockPos bay, Container bin, Container source,
                               int cursor, Item filter, StockPass pass) {
        var owner = KitTrussBlock.SHAPE.read(level, bay.above()).owner();
        if (owner == null
                || !(TransportBlockEntity.present(level, owner.below()) instanceof LocatorTableEntity bed)
                || !bed.active(level)) return Pull.IDLE;
        var origin = bed.getBlockPos();
        if (!bed.isEmpty() || level.hasNeighborSignal(owner) || level.hasNeighborSignal(origin)) return Pull.IDLE;
        var jig = bed.mate(level);
        if (jig == null || level.hasNeighborSignal(jig.getBlockPos())) return Pull.IDLE;
        var die = bed.intake(level);
        boolean queued = die == null || die.cycles() == 0;
        var jobs = queued ? pending(level, jig) : List.of(new KitOrder(die.die().product(), 1));
        if (jobs.isEmpty() || !queued && jig.stalled(level)) return Pull.IDLE;
        var ports = MachinePorts.resolve(level, origin, bed.getBlockState());
        var reach = bed.track(level, level.getBlockState(owner));
        if (reach == null || !reach.paths().containsKey(bay)
                || !PreassemblyHeadEntity.reachable(origin, bay, ports)) return Pull.IDLE;
        var live = PickSheet.inspect(level, origin, null, ports, reach, 1);
        var arrivals = new AssemblyArrivals(bay);
        if (!arrivals.inspect(level, origin, ports, reach)) return Pull.stopped(Phase.CLOSED);
        var stock = arrivals.join(live);
        var shelf = new LinkedHashMap<Item, Integer>();
        var slots = new LinkedHashMap<Item, Integer>();
        for (int n = 0; n < source.getContainerSize(); n++) {
            int slot = (cursor + n) % source.getContainerSize();
            var stack = source.getItem(slot);
            // The carousel may include an input bin. Never take stock
            // already counted on this very truss for a circular delivery.
            if (stack.isEmpty() || !stack.isComponentsPatchEmpty() || live.contains(stack)) continue;
            // Price a possible alternate drawing against the shipment
            // that can actually get through this gate.
            if (filter != Items.AIR && !stack.is(filter)) continue;
            var formed = pass.offer(stack.getItem());
            if (formed == Items.AIR) continue;
            int amount = stack.getCount();
            if (pass != StockPass.DIRECT) {
                var from = StockCarouselEntity.owner(source, slot);
                int free = RestockCall.surplus(level, from, stack.getItem());
                if (free <= 0) continue;
                amount = Math.min(amount, free);
            }
            slots.putIfAbsent(formed, slot);
            shelf.merge(formed, amount, Integer::sum);
        }
        boolean tooling = false;
        for (var tool : reach.tools()) {
            var store = tool.below();
            if (PreassemblyHeadEntity.reachable(origin, store, ports)
                    && KitReach.live(level, store) && PickSheet.stockroom(level, store)) {
                tooling = true;
                break;
            }
        }
        Pull fallback = Pull.IDLE;
        for (var job : jobs) {
            var product = job.item();
            var preferred = job.tool() == 0 ? jig.drawing(level, product) : DieMark.resolve(level, job);
            if (preferred == null) continue;
            var due = AssemblyCosts.quote(level, preferred, stock, shelf, tooling);
            if (queued && job.tool() == 0 && (due == null || due.count() != 0)) {
                for (var alternative : jig.alternatives(level, product)) {
                    var price = AssemblyCosts.quote(level, alternative, stock, shelf, tooling);
                    if (price != null && price.betterThan(due)) due = price;
                }
            }
            if (due == null) continue;
            // If the drum already has a complete kit on the way, allow
            // it to change tools before sending parts for another order.
            if (due.count() == 0) return Pull.READY;
            for (var row : slots.entrySet()) {
                var part = row.getKey();
                int units = due.parts().getOrDefault(part, 0);
                if (units <= 0) continue;
                int room = arrivals.room(bin, part);
                if (room == 0) {
                    fallback = Pull.stopped(Phase.CLOSED);
                    continue;
                }
                var raw = source.getItem(row.getValue()).getItem();
                return new Pull(Phase.SENT, row.getValue(), raw, -1, null, bay, Math.min(units, room));
            }
            if (fallback == Pull.IDLE) {
                for (var row : due.parts().entrySet()) {
                    if (filter != Items.AIR && row.getKey() != filter) continue;
                    if (row.getValue() > 0) {
                        fallback = Pull.shortage(pass.input(row.getKey()), -1);
                        break;
                    }
                }
            }
        }
        return fallback;
    }

    /// A stock drum deliberately leaves the table blank when no complete
    /// kit is available. Read that dry call without turning the drum or
    /// signing its ticket. Conflicting controllers cannot share a request.
    private static List<KitOrder> pending(ServerLevel level, JigTableEntity table) {
        List<KitOrder> orders = List.of();
        for (var direction : KitTrussBlock.SIDES) {
            var pos = table.getBlockPos().relative(direction);
            if (!(TransportBlockEntity.present(level, pos) instanceof DieDrumEntity drum)) continue;
            var next = drum.requests(level, table);
            if (next.isEmpty()) continue;
            if (!orders.isEmpty()) return List.of();
            orders = next;
        }
        return orders;
    }
}
