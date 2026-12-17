package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/// Count what is still on the dedicated lanes, not what a feeder once
/// promised. Breaking a belt, unloading a parcel or turning a line around
/// takes effect on the next request. Nothing is written to the world.
final class AssemblyArrivals extends StockInlets<ServerLevel> {
    private final Map<Item, Integer> pending = new HashMap<>();
    private final Map<Item, Integer> docking = new HashMap<>();
    private final BlockPos target;
    private int visited;
    private StockPass path = StockPass.DIRECT;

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

    @Override protected boolean segment(ServerLevel level, BlockPos pos, Direction flow, boolean up, boolean here, int depth) {
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null) return true;
        if (!up && flow.getAxis().isHorizontal() && state.getBlock() instanceof AlloyFurnaceBlock
                && TransportBlockEntity.present(level, pos) instanceof ProcessBuffer chamber && !chamber.isRemoved()) {
            var ports = MachinePorts.resolve(level, pos, state);
            if (ports.side(Role.PRODUCT) != flow) return true;
            if (++visited > LIMIT) return false;
            // Plate in the charging tray, committed hot blank and finished
            // plate on the discharge lip are three distinct locations.
            // Residual fuel heat on its own is never a plate.
            var steel = ContentRegistry.STEEL_PLATE.get();
            int units = chamber.staged(Role.FEED, ContentRegistry.IRON_PLATE.get())
                    + chamber.staged(Role.PRODUCT, steel) + (state.getValue(AlloyFurnaceBlock.PROGRESS) > 0 ? 1 : 0);
            if (units > 0) add(path.arriving(steel, false), units, here);
            var inlet = ports.side(Role.FEED);
            if (!inlet.getAxis().isHorizontal() || inlet == flow || depth == DemandFeederEntity.REACH) return true;
            var upstream = pos.relative(inlet);
            var feeder = PowerCableBlock.loaded(level, upstream);
            if (feeder == null || !feeder.is(ContentRegistry.BELT.get())
                    || ConveyorGeometry.slope(feeder) != TransportBlock.Slope.FLAT) return true;
            var downstream = path;
            path = path.alloy(state, false);
            boolean complete = segment(level, upstream, inlet.getOpposite(), false, here, depth + 1);
            path = downstream;
            return complete;
        }
        if (!pointsAlong(state, flow, up)) return true;
        if (!(TransportBlockEntity.present(level, pos) instanceof TransportBlockEntity belt)
                || !TransportBlockEntity.available(level, pos)) return true;
        if (++visited > LIMIT) return false;
        var downstream = path;
        var head = BeltCrown.head(level, pos, state);
        if (head != null) {
            var through = downstream.add(level, pos, head, false);
            if (through == null) return true;
            path = through;
        }
        var item = belt.plainCargo();
        if (item != null && item != Items.AIR) {
            var incoming = path.arriving(item, belt.sealedCargo());
            if (incoming != Items.AIR) add(incoming, 1, here);
        }
        boolean complete = depth == DemandFeederEntity.REACH || scan(level, pos, state, here, depth + 1);
        // A branch without rolls must not inherit its neighbor's recipe.
        path = downstream;
        return complete;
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
