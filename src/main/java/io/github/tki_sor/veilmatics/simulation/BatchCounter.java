package io.github.tki_sor.veilmatics.simulation;

/// Mechanical tally: the last tooth stays in the window until another piece arrives.
/// Changing the gear starts a new lot; it never rewrites the cumulative count.
public final class BatchCounter {
    public static final int MAX_LOT = 64;
    private long total;
    private int lot = 8;
    private int tooth;
    private long pulseUntil;

    public long total() { return total; }
    public int lot() { return lot; }
    public int tooth() { return tooth; }
    public long pulseUntil() { return pulseUntil; }
    public boolean conducting(long now) { return now < pulseUntil && pulseUntil - now <= 3; }
    public int signal() { return lot == 0 ? 0 : tooth * 15 / lot; }

    public void restore(long count, int gear, int progress, long until) {
        total = Math.max(0, count);
        lot = Math.clamp(gear, 0, MAX_LOT);
        tooth = Math.clamp(progress, 0, lot);
        pulseUntil = Math.max(0, until);
    }

    public void advance(long now) {
        if (total < Long.MAX_VALUE) total++;
        if (lot == 0) return;
        tooth = tooth == lot ? 1 : tooth + 1;
        // Redstone changes on the next scheduled tick, never inside an inventory callback.
        if (tooth == lot) pulseUntil = now + 3;
    }

    public void preset(int gear) {
        lot = Math.clamp(gear, 0, MAX_LOT);
        tooth = 0;
        pulseUntil = 0;
    }

    public void shift() {
        preset(lot == 0 ? 1 : lot < 4 ? 4 : lot < 8 ? 8 : lot < 16 ? 16 : lot < 32 ? 32 : lot < 64 ? 64 : 0);
    }

    public void zero() {
        total = 0;
        preset(lot);
    }
}
