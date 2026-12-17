package io.github.tki_sor.veilmatics.simulation;

/// Four captive sockets, north first, then clockwise. The low nibble records
/// actual cartridges, the high nibble records which of those are full.
/// A charge stroke and a return stroke both advance exactly one ratchet.
public final class PhaseWheel {
    public static final int RATCHET_TICKS = 6, SEATS = 4;
    private static final int RIM = (1 << SEATS) - 1;

    private PhaseWheel() {}

    public static int sanitize(int state) {
        int mask = state & RIM;
        return mask | (mask << SEATS & state);
    }

    public static boolean occupied(int state, int seat) { return (state & 1 << (seat & 3)) != 0; }
    public static boolean full(int state, int seat) { return occupied(state >>> SEATS, seat); }
    public static int cells(int state) { return Integer.bitCount(state & RIM); }
    public static int charged(int state) { return cells(state >>> SEATS); }
    public static int signal(int state) { return 15 * charged(state) / SEATS; }

    private static int next(int mask, int preferred) {
        mask &= RIM;
        if (mask == 0) return -1;
        int start = preferred & 3;
        return (start + Integer.numberOfTrailingZeros((mask | mask << SEATS) >>> start)) & 3;
    }

    public static int select(int state, int start) { return next(state, start); }

    public static int raise(int state, int seat) {
        return seat < 0 || seat >= SEATS ? state : state & ~(0x11 << seat);
    }

    public static int place(int state, int start, boolean charged) {
        int seat = next(~state, start);
        return seat < 0 ? state : state | (charged ? 0x11 : 0x01) << seat;
    }

    /// The winding shoe can still fill empty sockets under a reserve hold.
    /// The cam never invents a cell and cannot charge a second time.
    public static int index(int state, int start, boolean filling, boolean hold) {
        if (!filling && hold) return state;
        int flipped = transfer(state, start, filling);
        return flipped == state ? state : advance(flipped);
    }

    /// Fixed racks use the same contacts, but their cells do not rotate.
    public static int transfer(int state, int start, boolean filling) {
        int full = state >>> SEATS;
        int seat = next(filling ? state & ~full : full, start);
        return seat < 0 ? state : state ^ (0x10 << seat);
    }

    public static int advance(int state) {
        return ((state & 0x77) << 1) | ((state & 0x88) >>> 3);
    }

    public static boolean moving(long last, long now) {
        return last >= 0 && last <= now && now - last < RATCHET_TICKS;
    }
}
