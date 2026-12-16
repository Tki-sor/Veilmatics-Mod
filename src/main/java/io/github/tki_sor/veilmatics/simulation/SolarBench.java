package io.github.tki_sor.veilmatics.simulation;

/// Projection shared by the dial's painter and its hit test. One tile is
/// one block, including the four reserved connections around the turbine.
/// Retain outer rows when a trial tower is temporarily lowered.
public final class SolarBench {
    public static final int X = 52, Y = 70, PITCH = 5, ORBIT = 47;
    public static final int TURN_TICKS = Electrical.TICKS_PER_SECOND * 24;
    private static final long[] MASKS = new long[SolarArc.HEIGHT + 1];

    static {
        for (int h = 1; h <= SolarArc.HEIGHT; ++h)
            for (int ray = 0; ray < SolarArc.RAYS; ++ray)
                for (int step = SolarArc.start(ray); step <= SolarArc.reach(h, ray); ++step)
                    MASKS[h] |= SolarArc.bit(ray, step);
    }

    private SolarBench() {}

    public static long available(int height) {
        return height >= 1 && height <= SolarArc.HEIGHT ? MASKS[height] : 0;
    }

    public static int tile(double pointer, int origin) {
        return (int) Math.floor((pointer - origin + PITCH / 2) / PITCH);
    }

    public static int ray(int east, int south) {
        int dx = Math.abs(east), dz = Math.abs(south);
        if (dx == 0) return south < 0 ? 0 : 4;
        if (dz == 0) return east < 0 ? 6 : 2;
        if (dx != dz) return -1;
        if (south < 0) return east < 0 ? 7 : 1;
        return east < 0 ? 5 : 3;
    }

    public static long socket(int east, int south) {
        return SolarArc.bit(ray(east, south), Math.max(Math.abs(east), Math.abs(south)));
    }

    public static long underPointer(double x, double y) {
        return socket(tile(x, X), tile(y, Y));
    }

    public static int tier(long site) {
        for (int h = 1; h <= SolarArc.HEIGHT; ++h)
            if ((available(h) & site) != 0) return h;
        return 0;
    }

    public static boolean rim(double x, double y) {
        double dx = x - X - .5, dy = y - Y - .5;
        double sq = dx * dx + dy * dy;
        return sq >= 43 * 43 && sq <= 51 * 51;
    }

    public static double phaseAt(double x, double y) {
        double turn = Math.atan2(X + .5 - x, y - Y - .5) / Math.TAU;
        return turn < 0 ? 1 + turn : turn;
    }

    public static int light(double phase, boolean rain) {
        return SolarArc.sunlight((phase - .5) * 360, rain ? 1 : 0, 0);
    }

    public static int watts(long sites, int height, int light) {
        return SolarArc.potential(Long.bitCount(sites & available(height)), light);
    }
}
