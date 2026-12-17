package io.github.tki_sor.veilmatics.simulation;

/// A stool is a permanent rootstock, not a log generator in the neighboring
/// forest. Only its exposed crown can put work on the common cutter.
public final class Coppice {
    public static final int LIMIT = 16, REACH = 8, JOULES = 2_400, WATER_MB = 250;
    public static final int WINDOW_J = 25;
    public static final int CLEAR = 0, EMPTY = 1, ORPHAN = 2, SHARED = 3,
            UNSEEN = 4, WIDE = 5, NIGHT = 6, ROOF = 7;
    public static final int CUT = 1 << 13, DRAW = 14;

    // The mill's inspection map never sends a world position. A relative
    // coordinate, crown flags and a hood bit fit in one signed menu word.
    // Zero is an unused bed, even at the extreme NW corner.
    private static final int SIDE = 2 * REACH + 1;
    private static final int TOP = 1 << 13, OPEN = 1 << 14;

    public static int crown(int x, int y, int z, boolean top, boolean clear) {
        if (x < -REACH || x > REACH || y < -REACH || y > REACH || z < -REACH || z > REACH)
            throw new IllegalArgumentException("outside grove");
        int offset = 1 + (x + REACH) + SIDE * ((z + REACH) + SIDE * (y + REACH));
        return offset | (top ? TOP : 0) | (top && clear ? OPEN : 0);
    }

    public static int east(int word) { return ((word & (TOP - 1)) - 1) % SIDE - REACH; }
    public static int south(int word) { return ((word & (TOP - 1)) - 1) / SIDE % SIDE - REACH; }
    public static int rise(int word) { return ((word & (TOP - 1)) - 1) / SIDE / SIDE - REACH; }
    public static boolean top(int word) { return (word & TOP) != 0; }
    public static boolean open(int word) { return (word & OPEN) != 0; }

    /// Sunlit beds use the cutter motor. A hood over a shaded bed instead
    /// takes a same-size moon pulse. The two paths never bill one crown twice.
    public static final int LIGHT = 23, DARK = 1 << 28, LENS_ACTIVE = 1 << 29;
    public static final int HOOD = 0x8000;

    public static int profile(int beds, int sun, int lenses, boolean night) {
        int active = sun + lenses;
        if (sun < 0 || lenses < 0 || (night && sun != 0)) throw new IllegalArgumentException("incompatible crops");
        return pack(beds, active, active > 0 ? CLEAR : night ? NIGHT : ROOF)
                | lenses << LIGHT | (night ? DARK : 0);
    }

    public static int lenses(int program) { return program >>> LIGHT & 31; }
    public static int sun(int program) { return lit(program) - lenses(program); }
    public static int recentJ(int program) { return program >>> DRAW & 511; }
    public static boolean hood(int word) { return (word & HOOD) != 0; }

    private Coppice() {}

    public static int pack(int beds, int lit, int fault) {
        if (beds < 0 || beds > LIMIT || lit < 0 || lit > beds || fault < CLEAR || fault > ROOF)
            throw new IllegalArgumentException("invalid canopy");
        return beds | lit << 5 | fault << 10;
    }

    public static int beds(int program) { return program & 31; }
    public static int lit(int program) { return program >>> 5 & 31; }
    public static int fault(int program) { return program >>> 10 & 7; }
    public static int watts(int lit) { return lit * (20 / PowerWindow.TICKS) * WINDOW_J; }
    public static int cycle(int lit) {
        return lit <= 0 ? 0 : Math.ceilDiv(JOULES, lit * WINDOW_J) * PowerWindow.TICKS;
    }
}
