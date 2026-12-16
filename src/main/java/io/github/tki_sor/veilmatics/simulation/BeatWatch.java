package io.github.tki_sor.veilmatics.simulation;

/// An edge detector feeds this retriggerable timer. A permanently high input
/// is just one delivery. Learning locks after three receipts, so the first
/// outage can never train the instrument to accept an even longer outage.
public record BeatWatch(int limit, long last, int interval, boolean learning) {
    public static final int MIN = 8;
    public static final int MAX = 120 * Electrical.TICKS_PER_SECOND;
    private static final int MAX_INTERVAL = (MAX - 2) * 4 / 5;
    public static final BeatWatch FACTORY = new BeatWatch(3 * Electrical.TICKS_PER_SECOND, -1, 0, false);

    public BeatWatch {
        if (limit < MIN || limit > MAX || interval < 0 || interval > MAX_INTERVAL || last < -1)
            throw new IllegalArgumentException("Invalid delivery timer");
    }

    public static BeatWatch restore(int limit, boolean learning, int interval, long last) {
        if (limit < MIN || limit > MAX || interval < 0 || interval > MAX_INTERVAL || last < -1) return FACTORY;
        return new BeatWatch(limit, last, learning && last >= 0 ? interval : 0, learning);
    }

    public boolean armed() { return !learning && last >= 0; }
    public int samples() { return last < 0 ? 0 : interval == 0 ? 1 : 2; }
    public int elapsed(long tick) {
        return last < 0 ? 0 : Math.clamp(tick - last, 0, Integer.MAX_VALUE);
    }

    /// A delivery exactly on the limit is still on time.
    public boolean missed(long tick) { return armed() && elapsed(tick) > limit; }
    public int delay(long tick) { return Math.clamp(limit + 1 - elapsed(tick), 1, MIN); }

    public BeatWatch trip(long tick) {
        if (tick < 0 || last == tick) return this;
        if (!learning) return new BeatWatch(limit, tick, 0, false);
        if (last < 0 || tick < last || elapsed(tick) > MAX_INTERVAL) return new BeatWatch(limit, tick, 0, true);
        int gap = elapsed(tick);
        if (interval == 0) return new BeatWatch(limit, tick, gap, true);
        int grace = (Math.max(interval, gap) * 5 + 3) / 4 + 2;
        return new BeatWatch(Math.clamp(grace, MIN, MAX), tick, 0, false);
    }

    public BeatWatch learn() { return new BeatWatch(limit, -1, 0, true); }
    public BeatWatch park() { return last < 0 ? this : new BeatWatch(limit, -1, 0, learning); }

    public BeatWatch seconds(int value) {
        return new BeatWatch(Math.clamp(value, 1, 64) * Electrical.TICKS_PER_SECOND, -1, 0, false);
    }

    public BeatWatch step() {
        for (int setting = 1; setting <= 64; setting *= 2)
            if (setting * Electrical.TICKS_PER_SECOND > limit) return seconds(setting);
        return seconds(1);
    }
}
