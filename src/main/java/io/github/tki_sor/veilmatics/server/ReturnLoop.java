package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.DemandFeederEntity.Phase;
import io.github.tki_sor.veilmatics.server.DemandFeederEntity.Pull;
import java.util.HashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/// A standing order can take back spare lots on a real, dedicated belt.
/// Only the drum's gray bin → demand feeder → its own finished-goods
/// store is a loop. A neighboring storage chest is never a remote source.
/// This is a quotation, not a reservation: no inventory or route survives
/// the tick. The feeder still removes and dispatches each physical piece.
record ReturnLoop(BlockPos sender, SupplyLine line, Container spare, StockSchedule destination,
                  JigTableEntity table, List<KitOrder> rows, boolean paused) {
    static @Nullable ReturnLoop find(ServerLevel server, BlockPos bin) {
        var source = FreightBay.find(server, bin);
        if (source == null) return null;
        DieDrumEntity owner = null;
        for (var face : KitTrussBlock.SIDES) {
            if (TransportBlockEntity.present(server, bin.relative(face)) instanceof DieDrumEntity drum
                    && drum.restocking() && drum.getBlockState().getValue(DieDrumBlock.FACING) == face) {
                if (owner != null) return null; // A shared return shelf has no sole consignee.
                owner = drum;
            }
        }
        return owner == null ? null : owner.loop(server, bin, source);
    }

    static @Nullable ReturnLoop connect(ServerLevel server, BlockPos bin, Container spare,
                                        StockSchedule warehouse, JigTableEntity jig, List<KitOrder> rows) {
        if (spare == warehouse.bay()) return null;
        var target = jig.getBlockPos().relative(warehouse.side());
        for (var face : KitTrussBlock.SIDES) {
            var port = bin.relative(face);
            if (!(TransportBlockEntity.present(server, port) instanceof DemandFeederEntity feeder)
                    || feeder.getBlockState().getValue(DemandFeederBlock.FACING) != face
                    || !FreightBay.online(server, port)) continue;
            var route = SupplyLine.follow(server, port, face, target);
            // A bin beneath another gantry is already an active call
            // destination. Do not claim or stall that line as a return.
            if (route.endpoint() != warehouse.bay() || route.length() <= 0
                    || AssemblyCall.sink(server, route.endpoint())) continue;
            boolean paused = server.hasNeighborSignal(port);
            if (!paused || !route.traffic().isEmpty())
                return new ReturnLoop(port, route, spare, warehouse, jig, rows, paused);
        }
        return null;
    }

    private boolean onSlide(Item item) {
        return table.product() == item && (table.booked() || table.slide() > 0);
    }

    /// Empty out a return first. Only a real arrival lights the full shutter;
    /// the drum can meanwhile index another drawing whose ingredients are ready.
    boolean returning(Item item) {
        if (line.count(item) > 0) return true;
        if (paused || onSlide(item)) return false;
        for (int i = 0; i < spare.getContainerSize(); i++) {
            var piece = spare.getItem(i);
            if (piece.is(item) && piece.isComponentsPatchEmpty()) return true;
        }
        return false;
    }

    Pull request(ServerLevel server, List<ItemStack> traffic, int depth, Container from, int cursor) {
        if (from != spare || paused) return Pull.stopped(Phase.HOLD);
        if (traffic.size() >= depth) return Pull.READY;
        var landing = new HashMap<Item, Integer>();
        for (var piece : traffic) {
            if (!piece.isComponentsPatchEmpty()) return Pull.stopped(Phase.CLOSED);
            landing.merge(piece.getItem(), piece.getCount(), Integer::sum);
        }
        boolean jam = false;
        int slots = from.getContainerSize();
        for (int n = 0; n < slots; n++) {
            int slot = (cursor + n) % slots;
            var piece = from.getItem(slot);
            if (piece.isEmpty() || !piece.isComponentsPatchEmpty() || onSlide(piece.getItem())) continue;
            for (var row : rows) {
                if (!piece.is(row.item())) continue;
                int pending = landing.getOrDefault(row.item(), 0);
                if (pending + destination.stored(row.item()) >= row.target()) break;
                if (!AssemblyArrivals.fits(destination.bay(), row.item(), landing)) {
                    jam = true;
                    break;
                }
                return Pull.pick(slot, row.item(), -1);
            }
        }
        return jam ? Pull.stopped(Phase.CLOSED) : Pull.IDLE;
    }
}
