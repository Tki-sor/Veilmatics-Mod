package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import java.util.Comparator;
import java.util.PriorityQueue;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// Shared forecast for demand feeders and bulk deliveries. Neither a dispatch nor a
/// receipt here credits a technology or prevents any bench from doing work.
/// Dedicated belts hand off the same one-piece stack object until it reaches
/// the tray. The only saved record rides on a real parcel, never on an item
/// component or in a separate inventory that could outlive the shipment.
final class SampleDispatch {
    private static final int TIMEOUT = (DemandFeederEntity.REACH + 3) * BeltTransfer.STANDARD_TICKS;
    private static final int BULK_TIMEOUT = 20 * 60;
    private static final int LIFT_TIMEOUT = TIMEOUT + DemandFeederEntity.REACH
            * Math.max(0, TransportBlock.Lift.TRAVEL_TICKS - BeltTransfer.STANDARD_TICKS);

    // Belts have batch=0. A ropeway or roller deck can hold 1..16 samples,
    // even after being split. Snapshot the count before the owner mutates it.
    record Trip(ItemStack cargo, Item part, GlobalPos target, long sentAt, int batch, boolean lifted) {
        Trip(ItemStack cargo, Item part, GlobalPos target, long sentAt, int batch) {
            this(cargo, part, target, sentAt, batch, false);
        }
        Trip(ItemStack cargo, Item part, GlobalPos target, long sentAt) {
            this(cargo, part, target, sentAt, 0);
        }

        int units() { return Math.max(1, batch); }
        int timeout() { return batch > 0 ? BULK_TIMEOUT : lifted ? LIFT_TIMEOUT : TIMEOUT; }

        /// Elevator stages take longer than a belt. Allow one bounded
        /// extension, measured from the original dispatch, without renewing
        /// an expired lease or booking the same sample a second time.
        Trip intoLift(ServerLevel level) {
            if (lifted || batch > 0) return this;
            var dispatch = ResearchLedger.get(level).dispatch;
            if (dispatch.moving.get(cargo) != this || level.getServer().overworld().getGameTime() > deadline())
                return this;
            var extended = new Trip(cargo, part, target, sentAt, 0, true);
            dispatch.moving.put(cargo, extended);
            dispatch.history.add(extended);
            return extended;
        }
        long deadline() { return sentAt + timeout(); }

        /// Only a live reservation can address a roller-deck delivery. A
        /// stale NBT label or reloaded cargo is not enough on its own.
        @Nullable BlockPos destination(ServerLevel server) {
            if (target.dimension() != server.dimension() || !cargo.is(part)) return null;
            return ResearchLedger.get(server).dispatch.moving.get(cargo) == this ? target.pos() : null;
        }

        void save(ValueOutput out) {
            out.store("sample_target", GlobalPos.CODEC, target);
            out.putLong("sample_departed", sentAt);
            if (lifted) out.putBoolean("sample_lift", true);
        }

        static @Nullable Trip read(ValueInput input, ItemStack cargo) {
            return read(input, cargo, false);
        }

        private static @Nullable Trip read(ValueInput input, ItemStack cargo, boolean bulk) {
            if (cargo.isEmpty() || cargo.getCount() > (bulk ? RopeSpan.BATCH : 1)
                    || !cargo.isComponentsPatchEmpty()) return null;
            long departed = input.getLongOr("sample_departed", -1);
            if (departed < 0) return null;
            var target = input.read("sample_target", GlobalPos.CODEC).orElse(null);
            return target == null ? null : new Trip(cargo, cargo.getItem(), target, departed,
                    bulk ? cargo.getCount() : 0, !bulk && input.getBooleanOr("sample_lift", false));
        }
    }

    /// A bulk booking travels with the only real stack. It never locks a
    /// destination, and only the gate can convert it to one-piece receipts.
    static final class Shipment {
        private @Nullable Trip trip;

        void load(ValueInput input, ItemStack stack) { trip = Trip.read(input, stack, true); }

        boolean stamped(ItemStack cargo) {
            return trip != null && trip.cargo == cargo && trip.units() == cargo.getCount();
        }

        void save(ValueOutput output) {
            if (trip != null && trip.cargo.getCount() == trip.units()) trip.save(output);
        }

        void resume(ServerLevel level, BlockPos pos) {
            if (trip != null) trip = ResearchLedger.get(level).dispatch.resume(level, pos, trip);
        }

        void suspend(ServerLevel level) {
            if (trip != null) ResearchLedger.get(level).dispatch.release(trip);
        }

        void clear(ServerLevel level) {
            suspend(level);
            trip = null;
        }

        void book(ServerLevel level, @Nullable SampleIntake target, ItemStack stack) {
            clear(level);
            if (target == null || stack.isEmpty() || stack.getCount() > RopeSpan.BATCH
                    || !stack.isComponentsPatchEmpty()) return;
            var dispatch = ResearchLedger.get(level).dispatch;
            // A dedicated feeder's line may have been redirected while
            // this exact parcel was still on a belt. Retire that old trip.
            dispatch.landed(stack);
            trip = dispatch.register(new Trip(stack, stack.getItem(),
                    GlobalPos.of(level.dimension(), target.getBlockPos()),
                    level.getServer().overworld().getGameTime(), stack.getCount()));
        }

        @Nullable BlockPos destination(ServerLevel level, ItemStack contents) {
            return trip != null && trip.cargo == contents ? trip.destination(level) : null;
        }

        boolean boundFor(ServerLevel level, SampleIntake target, ItemStack stack) {
            return trip != null && trip.cargo == stack
                    && ResearchLedger.get(level).dispatch.boundFor(level, target, stack);
        }

        /// The remainder keeps its original deadline. A piece on a belt
        /// gets its own shorter lease only after the real belt took it.
        void split(ServerLevel level, ItemStack rest) {
            var old = trip;
            if (old == null) return;
            var dispatch = ResearchLedger.get(level).dispatch;
            dispatch.release(old);
            trip = rest.isEmpty() ? null : dispatch.register(
                    new Trip(rest, old.part, old.target, old.sentAt, rest.getCount()));
        }

        /// Deliver one already booked unit even if the project was paused
        /// mid-flight. A full intake leaves every remaining unit on the gate.
        boolean deliver(ServerLevel level, SampleIntake target, ItemStack one, ItemStack rest, Direction from) {
            var old = trip;
            if (old == null || !target.canPark(level)) return false;
            var dispatch = ResearchLedger.get(level).dispatch;
            split(level, rest);
            var piece = dispatch.sent(level, target, one);
            if (piece != null) {
                try {
                    if (target.receiveFromBelt(level, one, true, from)) return true;
                } finally {
                    dispatch.release(piece);
                }
            }
            clear(level);
            trip = dispatch.register(old);
            return false;
        }
    }

    private final Map<ItemStack, Trip> moving = new IdentityHashMap<>();
    // Chunks can reload in a different order from the original departures.
    private final PriorityQueue<Trip> history = new PriorityQueue<>(Comparator.comparingLong(Trip::deadline));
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
        // A supply belt may end at the same hub as a cable car. Either
        // can be followed by a 24-part gallery and a second graded spur.
        int behind = saved.batch > 0 ? RopeSpan.MAX_RUN + RopeSpan.MAX_RISE + 2 * RopeSpan.MAX_MAST
                : 2 * DemandFeederEntity.REACH;
        int reach = behind + 27 + 2 * DemandFeederEntity.REACH;
        if (saved.target.dimension() != level.dimension() || now < saved.sentAt || now > saved.deadline()
                || !saved.target.pos().closerThan(belt, reach)) return null;
        return register(saved);
    }

    private @Nullable Trip register(Trip trip) {
        if (staged.containsKey(trip.cargo)) return null;
        var prior = moving.putIfAbsent(trip.cargo, trip);
        if (prior != null) return prior;
        history.add(trip);
        adjust(inTransit, trip.part, trip.units());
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
        if (trip != null) adjust(inTransit, trip.part, -trip.units());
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
            if (now >= trip.sentAt && now <= trip.deadline()) break;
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
