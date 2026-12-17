package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/// Shipping estimates used only by demand feeders. Neither a dispatch nor a
/// receipt here credits a technology or prevents any bench from doing work.
/// Dedicated belts hand off the same one-piece stack object until it reaches
/// the tray. No stack components, block scans or saved reservations are needed.
final class SampleDispatch {
    private static final int TIMEOUT = (DemandFeederEntity.REACH + 3) * BeltTransfer.STANDARD_TICKS;
    private record Trip(ItemStack cargo, Item part, GlobalPos target, long sentAt) {}

    private final Map<ItemStack, Trip> moving = new IdentityHashMap<>();
    private final ArrayDeque<Trip> history = new ArrayDeque<>();
    private final Map<Item, Integer> inTransit = new IdentityHashMap<>();
    private final Map<Item, Integer> onTray = new IdentityHashMap<>();

    void stored(Item part, int delta) { adjust(onTray, part, delta); }

    private static void adjust(Map<Item, Integer> totals, Item part, int delta) {
        if (delta == 0) return;
        int next = totals.getOrDefault(part, 0) + delta;
        if (next <= 0) totals.remove(part);
        else totals.put(part, next);
    }

    void sent(ServerLevel level, AnalyzerEntity lab, ItemStack cargo) {
        if (cargo.getCount() != 1 || !cargo.isComponentsPatchEmpty() || moving.containsKey(cargo)) return;
        var trip = new Trip(cargo, cargo.getItem(), GlobalPos.of(level.dimension(), lab.getBlockPos()),
                level.getServer().overworld().getGameTime());
        moving.put(cargo, trip);
        history.addLast(trip);
        adjust(inTransit, trip.part, 1);
    }

    /// A switch of research while an ordered part is on its way must not jam
    /// the belt. Only this exact piece, at its intended bench, can be parked.
    boolean boundFor(ServerLevel level, AnalyzerEntity lab, ItemStack stack) {
        var trip = moving.get(stack);
        return trip != null && stack.is(trip.part) && trip.target.dimension() == level.dimension()
                && trip.target.pos().equals(lab.getBlockPos());
    }

    void landed(ItemStack stack) {
        var trip = moving.remove(stack);
        if (trip != null) adjust(inTransit, trip.part, -1);
    }

    /// A diverted, removed, stopped or unloaded line cannot claim supplies
    /// forever. The feeder still checks its own actual belt after the lease.
    void expire(long now) {
        while (!history.isEmpty()) {
            var trip = history.getFirst();
            if (moving.get(trip.cargo) != trip) {
                history.removeFirst();
                continue;
            }
            if (now >= trip.sentAt && now - trip.sentAt <= TIMEOUT) break;
            history.removeFirst();
            landed(trip.cargo);
        }
    }

    int scheduled(Item part) { return inTransit.getOrDefault(part, 0); }

    boolean covered(Item part, int amount) {
        return amount <= (long) onTray.getOrDefault(part, 0) + scheduled(part);
    }
}
