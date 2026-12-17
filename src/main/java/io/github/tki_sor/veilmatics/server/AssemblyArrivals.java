package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.BELT;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CHUTE;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Count what is still on the dedicated lanes, not what a feeder once
/// promised. Breaking a belt, unloading a parcel or turning a line around
/// takes effect on the next request. Nothing is written to the world.
final class AssemblyArrivals {
    private static final int LIMIT = 4 * DemandFeederEntity.REACH;
    private final Map<Item, Integer> pending = new HashMap<>();
    private final Map<Item, Integer> docking = new HashMap<>();
    private final BlockPos target;
    private int visited;

    AssemblyArrivals(BlockPos target) { this.target = target; }

    PickSheet.Survey join(PickSheet.Survey stock) { return stock.expecting(pending); }

    boolean inspect(ServerLevel level, BlockPos origin, MachinePorts ports, KitReach reach) {
        for (var bay : reach.paths().keySet()) {
            if (!PreassemblyHeadEntity.reachable(origin, bay, ports) || !KitReach.live(level, bay)
                    || !WorksCrateBlock.accepts(level.getBlockState(bay))
                    || !PickSheet.stockroom(level, bay)) continue;
            boolean here = bay.equals(target);
            AssemblyTransit.onOrder(level, bay).forEach((part, units) -> add(part, units, here));
            if (!scan(level, bay, null, here, 1)) return false;
        }
        return true;
    }

    boolean inspectBin(ServerLevel level) {
        AssemblyTransit.onOrder(level, target).forEach((item, amount) -> add(item, amount, true));
        return scan(level, target, null, true, 1);
    }

    boolean clear() { return docking.isEmpty(); }

    int waiting(Item part) { return docking.getOrDefault(part, 0); }

    private void add(Item part, int units, boolean here) {
        pending.merge(part, units, Integer::sum);
        if (here) docking.merge(part, units, Integer::sum);
    }

    /// Standard belts have exactly one outgoing edge. Following their
    /// predecessors from disjoint bins therefore visits each tile at most
    /// once, including a Y junction. Don't cross processors or diverters.
    private boolean scan(ServerLevel level, BlockPos pos, @Nullable BlockState receiver, boolean here, int depth) {
        boolean down = receiver != null && ConveyorGeometry.slope(receiver) == TransportBlock.Slope.DOWN;
        var inlet = down ? pos.above() : pos;
        if (down && !level.isEmptyBlock(inlet)) return true;
        // A lift may enter the bottom of the stock bin, another shaft,
        // a flat belt or the heel of a rise. Its path is still unique.
        if (!down && (receiver == null || ConveyorGeometry.admits(receiver, Direction.UP, false, true))
                && !segment(level, pos.below(), Direction.UP, false, here, depth)) return false;
        // A chute meets the bin or flat deck immediately below, never an
        // empty ramp mouth. Count packages already there even if paused.
        if (!down && (receiver == null || ConveyorGeometry.admits(receiver, Direction.DOWN, false, false))
                && !segment(level, pos.above(), Direction.DOWN, false, here, depth)) return false;
        for (var side : Direction.Plane.HORIZONTAL) {
            var flow = side.getOpposite();
            if (receiver != null && !ConveyorGeometry.admits(receiver, flow, down, false)) continue;
            var at = inlet.relative(side);
            if (!segment(level, at, flow, false, here, depth)
                    || !segment(level, at.below(), flow, true, here, depth)) return false;
        }
        return true;
    }

    private boolean segment(ServerLevel level, BlockPos pos, Direction flow, boolean up, boolean here, int depth) {
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null) return true;
        if (flow == Direction.UP) {
            if (!SupplyLine.straightLift(state)) return true;
        } else if (flow == Direction.DOWN) {
            if (!state.is(CHUTE.get())) return true;
        } else if (!state.is(BELT.get()) || TransportBlock.output(state) != flow
                || (ConveyorGeometry.slope(state) == TransportBlock.Slope.UP) != up) return true;
        if (!(TransportBlockEntity.present(level, pos) instanceof TransportBlockEntity belt)
                || !TransportBlockEntity.available(level, pos)) return true;
        if (flow.getAxis().isHorizontal() && ConveyorGeometry.slope(state) == TransportBlock.Slope.FLAT
                && BeltCrown.centered(level, pos, state))
            return true;
        if (++visited > LIMIT) return false;
        var item = belt.plainCargo();
        if (item != null && item != Items.AIR) add(item, 1, here);
        return depth == DemandFeederEntity.REACH || scan(level, pos, state, here, depth + 1);
    }

    /// One remaining slot cannot be promised to two different materials.
    /// This is a forecast only; the real transfer checks again on arrival.
    boolean fits(Container bin, Item part) {
        return fits(bin, part, docking);
    }

    int room(Container bin, Item part) { return room(bin, part, docking); }

    static boolean fits(Container bin, Item part, Map<Item, Integer> docking) {
        return room(bin, part, docking) > 0;
    }

    private static int room(Container bin, Item part, Map<Item, Integer> docking) {
        var parcel = part.getDefaultInstance();
        if (!bin.canPlaceItem(0, parcel)) return 0;
        if (docking.isEmpty()) return FreightBay.capacity(bin, parcel);
        var loads = new HashMap<>(docking);
        int empty = 0, space = -loads.getOrDefault(part, 0);
        loads.remove(part);
        for (int i = 0; i < bin.getContainerSize(); i++) {
            var held = bin.getItem(i);
            if (held.isEmpty()) ++empty;
            else if (held.is(part) && held.isComponentsPatchEmpty() && bin.canPlaceItem(i, parcel))
                space += Math.max(0, bin.getMaxStackSize(held) - held.getCount());
            else if (held.isComponentsPatchEmpty() && loads.containsKey(held.getItem())) {
                int gap = Math.max(0, bin.getMaxStackSize(held) - held.getCount());
                loads.merge(held.getItem(), -gap, Integer::sum);
            }
        }
        for (var entry : loads.entrySet()) if (entry.getValue() > 0)
            empty -= Math.ceilDiv(entry.getValue(), bin.getMaxStackSize(entry.getKey().getDefaultInstance()));
        return empty < 0 ? 0 : Math.max(0, space + empty * bin.getMaxStackSize(parcel));
    }
}
