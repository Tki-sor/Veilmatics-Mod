package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import java.util.Comparator;
import java.util.PriorityQueue;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// Shipping estimates used only by demand feeders. Neither a dispatch nor a
/// receipt here credits a technology or prevents any bench from doing work.
/// Dedicated belts hand off the same one-piece stack object until it reaches
/// the tray. The only saved record rides on a real parcel, never on an item
/// component or in a separate inventory that could outlive the shipment.
final class SampleDispatch {
    private static final int TIMEOUT = (DemandFeederEntity.REACH + 3) * BeltTransfer.STANDARD_TICKS;
    record Trip(ItemStack cargo, Item part, GlobalPos target, long sentAt) {
        void save(ValueOutput out) {
            out.store("sample_target", GlobalPos.CODEC, target);
            out.putLong("sample_departed", sentAt);
        }

        static @Nullable Trip read(ValueInput input, ItemStack cargo) {
            if (cargo.getCount() != 1 || !cargo.isComponentsPatchEmpty()) return null;
            long departed = input.getLongOr("sample_departed", -1);
            if (departed < 0) return null;
            var target = input.read("sample_target", GlobalPos.CODEC).orElse(null);
            return target == null ? null : new Trip(cargo, cargo.getItem(), target, departed);
        }
    }

    private final Map<ItemStack, Trip> moving = new IdentityHashMap<>();
    // Chunks can reload in a different order from the original departures.
    private final PriorityQueue<Trip> history = new PriorityQueue<>(Comparator.comparingLong(Trip::sentAt));
    private final Map<ItemStack, Trip> staged = new IdentityHashMap<>();
    private final Map<Item, Integer> inTransit = new IdentityHashMap<>();
    private final Map<Item, Integer> onTray = new IdentityHashMap<>();

    void stored(Item part, int delta) { adjust(onTray, part, delta); }

    private static void adjust(Map<Item, Integer> totals, Item part, int delta) {
        if (delta == 0) return;
        int next = totals.getOrDefault(part, 0) + delta;
        if (next <= 0) totals.remove(part);
        else totals.put(part, next);
    }

    @Nullable Trip sent(ServerLevel level, SampleIntake lab, ItemStack cargo) {
        if (cargo.getCount() != 1 || !cargo.isComponentsPatchEmpty()) return null;
        return register(new Trip(cargo, cargo.getItem(), GlobalPos.of(level.dimension(), lab.getBlockPos()),
                level.getServer().overworld().getGameTime()));
    }

    /// Never load the destination. A journey resumed after a save retains
    /// its original deadline, even if a player repeatedly reloads the belt.
    @Nullable Trip resume(ServerLevel level, BlockPos belt, Trip saved) {
        long now = level.getServer().overworld().getGameTime();
        if (saved.target.dimension() != level.dimension() || now < saved.sentAt || now - saved.sentAt > TIMEOUT
                || !saved.target.pos().closerThan(belt, 2 * DemandFeederEntity.REACH + 1)) return null;
        return register(saved);
    }

    private @Nullable Trip register(Trip trip) {
        if (staged.containsKey(trip.cargo)) return null;
        var prior = moving.putIfAbsent(trip.cargo, trip);
        if (prior != null) return prior;
        history.add(trip);
        adjust(inTransit, trip.part, 1);
        return trip;
    }

    void release(Trip trip) {
        if (moving.get(trip.cargo) == trip) landed(trip.cargo);
    }

    /// A switch of research while an ordered part is on its way must not jam
    /// the belt. Only this exact piece, at its intended bench, can be parked.
    boolean boundFor(ServerLevel level, SampleIntake lab, ItemStack stack) {
        var trip = moving.get(stack);
        return trip != null && stack.is(trip.part) && trip.target.dimension() == level.dimension()
                && trip.target.pos().equals(lab.getBlockPos());
    }

    /// A real sample on a turntable still counts as reserved, not as
    /// received. A stalled or unloaded table stops renewing its claims.
    void park(ServerLevel level, SampleIntake table, ItemStack one) {
        if (one.getCount() != 1 || !one.isComponentsPatchEmpty()) return;
        var trip = new Trip(one, one.getItem(), GlobalPos.of(level.dimension(), table.getBlockPos()),
                level.getServer().overworld().getGameTime());
        if (staged.put(one, trip) == null && moving.remove(one) == null) adjust(inTransit, trip.part, 1);
    }

    void landed(ItemStack stack) {
        var trip = moving.remove(stack);
        if (trip == null) trip = staged.remove(stack);
        if (trip != null) adjust(inTransit, trip.part, -1);
    }

    /// A diverted, removed, stopped or unloaded line cannot claim supplies
    /// forever. The feeder still checks its own actual belt after the lease.
    void expire(long now) {
        if (!staged.isEmpty()) staged.values().removeIf(trip -> {
            if (now >= trip.sentAt && now - trip.sentAt <= 30 && trip.cargo.is(trip.part)) return false;
            adjust(inTransit, trip.part, -1);
            return true;
        });
        while (!history.isEmpty()) {
            var trip = history.element();
            if (moving.get(trip.cargo) != trip) {
                history.remove();
                continue;
            }
            if (now >= trip.sentAt && now - trip.sentAt <= TIMEOUT) break;
            history.remove();
            landed(trip.cargo);
        }
    }

    int scheduled(Item part) { return inTransit.getOrDefault(part, 0); }

    /// Supply forecast only. A crate issue, like a belt feeder, may wait
    /// for a shipment already bound for the lab. Only the analyzer earns credit.
    int uncovered(Item part, int amount) {
        long promised = (long) onTray.getOrDefault(part, 0) + scheduled(part);
        return (int) Math.max(0L, amount - promised);
    }

    boolean covered(Item part, int amount) {
        return uncovered(part, amount) == 0;
    }
}
