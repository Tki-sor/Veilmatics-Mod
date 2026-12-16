package io.github.tki_sor.veilmatics.simulation;

/// A one-belt bench test with a single stack in the feeding crate. Measuring
/// distance in ordinary-belt ticks lets either belt be fitted mid-stroke.
/// There is no hidden second stack and no new cargo after the stop is reached.
public record WeighLot(int stop, int removed, int start) {
    public static final int STACK = 64;
    public static final int EXAMPLE = 4;
    private static final int STEP = BeltTransfer.STANDARD_TICKS, PERIOD = 2 * STEP;
    public static final WeighLot FIRST = new WeighLot(EXAMPLE, 0, 0);

    public WeighLot {
        if (stop < 1 || stop > STACK || removed < 0 || removed > STACK || start < 0
                || start >= PERIOD || removed == STACK && start != 0)
            throw new IllegalArgumentException("Invalid quantity stop");
    }

    /// The world, the comparator and the teaching meter share one rounding rule.
    /// A short stack must never close the final contact, even at 63/64.
    public static int signal(int count, int limit) {
        return count <= 0 ? 0 : count >= limit ? 15 : 1 + 14 * count / limit;
    }

    public record Reading(int crate, int belt, int pan, int removed, int part, int stop, int elapsed) {
        public int signal() { return WeighLot.signal(pan, stop); }
        public boolean full() { return pan == stop; }
        public boolean blocked() { return part == PERIOD; }
        public boolean empty() { return crate == 0 && belt == 0; }
        public float progress() { return Math.clamp((part - STEP) / (float) STEP, 0, 1); }
        public boolean finished() { return blocked() || empty(); }
    }

    public boolean spent() { return removed == STACK; }

    public int quota() { return Math.min(stop, STACK - removed); }

    /// Include the following article travelling right up to the closed gate.
    /// When the feeding crate runs out there is no extra stroke to draw.
    public int contacts() {
        return quota() + (stop + removed < STACK ? 1 : 0);
    }

    private int length() {
        return contacts() * PERIOD - start;
    }

    /// One-based, including the waiting article at the very end of a short lot.
    /// The first gap after a pickup may be as short as a single tick.
    public double contact(int ordinal) {
        if (ordinal < 1 || ordinal > contacts()) throw new IndexOutOfBoundsException(ordinal);
        return (ordinal * PERIOD - start) / (double) length();
    }

    public int ticks(boolean fast) {
        return Math.max(1, Math.ceilDiv(length() * BeltTransfer.stepTicks(fast), STEP));
    }

    public Reading at(double phase) {
        int age = (int) Math.floor(Math.clamp(phase, 0, 1) * length() + .0001);
        int accepted = Math.min(quota(), (start + age) / PERIOD);
        int part = start + age - accepted * PERIOD;
        int belt = part >= STEP ? 1 : 0;
        int crate = STACK - removed - accepted - belt;
        return new Reading(crate, belt, accepted, removed, part, stop, age);
    }

    /// The brass clamp cannot displace a single article already on the pan.
    /// Sliding the stop up while stalled permits the waiting article to cross
    /// on the next transfer, not at the instant the clamp is moved.
    public WeighLot adjust(Reading stock, int limit) {
        return limit < stock.pan() || limit == stop ? this : new WeighLot(limit, removed, start);
    }

    public double preserve(Reading stock) {
        if (spent()) return 1;
        int part = stock.blocked() && stop > stock.stop() ? PERIOD - 1 : stock.part();
        return Math.clamp((stock.pan() * PERIOD + part - start) / (double) length(), 0, 1);
    }

    /// Clearing an order advances the ledger, not the belt. The next frame
    /// retains a piece already in flight, including one at the closed gate.
    public WeighLot take(Reading stock) {
        if (stock.pan() == 0) return this;
        int carried = removed + stock.pan();
        if (carried == STACK) return new WeighLot(stop, STACK, 0);
        return new WeighLot(stop, carried, Math.min(PERIOD - 1, stock.part()));
    }
}
