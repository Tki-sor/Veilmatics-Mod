package io.github.tki_sor.veilmatics.simulation;

import java.util.ArrayList;

/// Charge is booked against the last ten ticks rather than a globally aligned clock.
/// Retain one previous bid on the boundary so an early consumer sees late neighbours.
public final class PowerWindow {
    public static final int TICKS = Electrical.TICKS_PER_SECOND / 2;
    public static final int LINE_J = Electrical.CABLE_W * TICKS / Electrical.TICKS_PER_SECOND;

    private static final class Tap {
        long owner;
        long lastBid;
        int priority;
        int nominalJ;
        int requestedJ;
        int paidJ;
        final short[] payments = new short[TICKS];

        void age(long now) {
            long gap = now - lastBid;
            if (gap == 0 || paidJ == 0) return;
            if (gap >= TICKS || gap < 0) {
                java.util.Arrays.fill(payments, (short) 0);
                paidJ = 0;
            } else {
                for (long t = lastBid + 1; t <= now; t++) {
                    int index = (int) (t % TICKS);
                    paidJ -= payments[index];
                    payments[index] = 0;
                }
            }
        }

        int paid(long now) {
            long gap = now - lastBid;
            if (gap >= TICKS || gap < 0 || paidJ == 0) return 0;
            int amount = paidJ;
            for (long t = lastBid + 1; t <= now; t++) amount -= payments[(int) (t % TICKS)];
            return amount;
        }
    }

    private final ArrayList<Tap> taps = new ArrayList<>(1);
    private long touched;

    public long touched() {
        return touched;
    }

    /// A short final instalment never demotes a machine for the next full cycle.
    public int available(long now, long owner, int nominalJ, int capacityJ, int priority) {
        if (nominalJ <= 0 || capacityJ <= 0) return 0;
        int used = 0, own = 0, reserved = 0, weights = nominalJ;
        for (int i = 0; i < taps.size(); i++) {
            var tap = taps.get(i);
            if (now < tap.lastBid || now - tap.lastBid > TICKS) continue;
            int paid = tap.paid(now);
            used += paid;
            if (tap.owner == owner) own += paid;
            else if (tap.priority > priority) reserved += tap.nominalJ;
            else if (tap.priority == priority) weights += tap.nominalJ;
        }
        int pool = Math.max(0, capacityJ - reserved);
        int allowance = weights <= pool ? nominalJ : (int) (((long) pool * nominalJ + weights - 1) / weights);
        return Math.max(0, Math.min(capacityJ - used, allowance - own));
    }

    public void record(long now, long owner, int nominalJ, int requestedJ, int deliveredJ, int priority) {
        if (now < 0 || deliveredJ < 0 || deliveredJ > LINE_J || requestedJ < deliveredJ || nominalJ < 0)
            throw new IllegalArgumentException("Invalid electrical transaction");
        touched = now;
        Tap entry = null;
        for (int i = 0; i < taps.size(); i++) {
            var tap = taps.get(i);
            if (tap.owner == owner) {
                entry = tap;
                break;
            }
            if (now - tap.lastBid > TICKS || now < tap.lastBid) entry = tap;
        }
        if (entry == null) {
            entry = new Tap();
            taps.add(entry);
        }
        entry.age(now);
        entry.owner = owner;
        entry.lastBid = now;
        entry.priority = priority;
        entry.nominalJ = nominalJ;
        entry.requestedJ = requestedJ;
        entry.payments[(int) (now % TICKS)] += (short) deliveredJ;
        entry.paidJ += deliveredJ;
    }

    /// On its upstream side a whole protected spur submits one bounded bid.
    /// Include live clients only, not a configured ceiling or a storage refill.
    /// A repeat visit by this job replaces, rather than duplicates, its own bid.
    public int branchJ(long now, long owner, int requestJ, int limitJ) {
        int total = Math.min(requestJ, limitJ);
        for (int i = 0; i < taps.size() && total < limitJ; i++) {
            var tap = taps.get(i);
            if (tap.owner == owner || tap.priority < 0 || now < tap.lastBid || now - tap.lastBid > TICKS) continue;
            total += Math.max(tap.requestedJ, tap.paid(now));
        }
        return Math.min(total, limitJ);
    }

    /// A single motor draw consumes a full line quantum. Do not let it jump an
    /// active protected bid at the exact instant the previous payment expires.
    public boolean acceptsBurst(long now) {
        for (int i = 0; i < taps.size(); i++) {
            var tap = taps.get(i);
            if (tap.paid(now) > 0 || tap.priority > 0 && now >= tap.lastBid && now - tap.lastBid <= TICKS)
                return false;
        }
        return true;
    }

    public int actualJ(long now) {
        int total = 0;
        for (int i = 0; i < taps.size(); i++) total += taps.get(i).paid(now);
        return total;
    }

    /// One consumer may split a single order over several parallel feeders.
    /// The station carries its actual share plus the *unfilled* part of the
    /// order, not a full copy of the order at every tap.
    public static final class Station {
        private static final class Bid {
            int requested, paid;
            boolean charging;
        }

        private final java.util.HashMap<Long, Bid> clients = new java.util.HashMap<>();
        private final long now;
        private final java.util.function.LongFunction<PowerWindow> at;
        private int actual;

        public Station(long now, java.util.function.LongFunction<PowerWindow> at) {
            this.now = now;
            this.at = at;
        }

        public void include(long source) {
            var line = at.apply(source);
            if (line == null) return;
            for (var tap : line.taps) {
                if (now < tap.lastBid || now - tap.lastBid >= TICKS) continue;
                var bid = clients.computeIfAbsent(tap.owner, ignored -> new Bid());
                int amount = tap.paid(now);
                bid.charging = tap.priority < 0;
                bid.paid += amount;
                actual += amount;
                bid.requested = Math.max(bid.requested, tap.requestedJ);
            }
        }

        public int actualJ() { return actual; }

        public int requestedJ() {
            int total = actual;
            for (var client : clients.entrySet()) {
                var bid = client.getValue();
                if (bid.requested <= bid.paid) continue;
                var load = bid.charging ? null : at.apply(client.getKey());
                int paid = load == null ? bid.paid : Math.max(bid.paid, load.actualJ(now));
                total += Math.max(0, bid.requested - paid);
            }
            return total;
        }
    }

    public int requestedJ(long now) {
        int total = 0;
        for (int i = 0; i < taps.size(); i++) {
            var tap = taps.get(i);
            if (now >= tap.lastBid && now - tap.lastBid < TICKS) total += Math.max(tap.requestedJ, tap.paid(now));
        }
        return total;
    }
}
