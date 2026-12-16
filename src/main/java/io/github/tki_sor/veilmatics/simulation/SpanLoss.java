package io.github.tki_sor.veilmatics.simulation;

/// One overhead span between two independent local buses. A mast pays one
/// four-hundredth of each incoming joule per block between the two sockets.
/// Only the unpaid fraction of a loss is carried; it is never usable energy.
public final class SpanLoss {
    public static final int MIN = 2;
    public static final int MAX = 32;
    public static final int SCALE = 400;
    public static final int BOOST_MAX = 2 * MAX;
    public static final int BOOST_SCALE = 4 * SCALE;
    private static final int CORE = BOOST_SCALE / 100;

    private SpanLoss() {}

    /// Smallest physical input that can meet this dispatch. A 4 kJ gross
    /// ceiling is applied here, before bidding at the remote source.
    public static int request(int wantedJ, int length, int debt) {
        return request(wantedJ, length, debt, false);
    }

    public static int output(int paidJ, int length, int debt) {
        return output(paidJ, length, debt, false);
    }

    public static int remainder(int paidJ, int length, int debt) {
        return remainder(paidJ, length, debt, false);
    }

    /// Raising the span from 200 V to 400 V halves the line current for the
    /// same load. The distance term falls to a quarter, plus a fixed one
    /// percent winding loss. Each tap keeps its original copper rating.
    public static int request(int wantedJ, int length, int debt, boolean boosted) {
        if (wantedJ <= 0 || length < MIN || length > (boosted ? BOOST_MAX : MAX)) return 0;
        int wanted = Math.min(wantedJ, PowerWindow.LINE_J);
        int scale = boosted ? BOOST_SCALE : SCALE;
        int net = scale - length - (boosted ? CORE : 0);
        return Math.min(PowerWindow.LINE_J, 1 + ((wanted - 1) * scale + debt) / net);
    }

    public static int output(int paidJ, int length, int debt, boolean boosted) {
        return paidJ - (boosted ? (paidJ * (length + CORE) + debt) / BOOST_SCALE
                : (paidJ * length + debt) / SCALE);
    }

    public static int remainder(int paidJ, int length, int debt, boolean boosted) {
        return boosted ? (paidJ * (length + CORE) + debt) % BOOST_SCALE : (paidJ * length + debt) % SCALE;
    }

    public static int ceilingW(int length) {
        return Electrical.CABLE_W * (SCALE - length) / SCALE;
    }

    public static int combinedW(int length) {
        return 2 * Electrical.CABLE_W * (BOOST_SCALE - CORE - length) / BOOST_SCALE;
    }

    public static int band(int watts) {
        return watts <= 0 ? 0 : Math.min(4, 1 + (watts - 1) / (Electrical.CABLE_W / 4));
    }

    /// A taut saddle at each end and an uninterrupted shallow curve between.
    /// Orthogonal runs sit at distinct heights and cannot clip at a crossing.
    public static float height(boolean eastWest, int length, float t) {
        float saddle = eastWest ? 14.25f : 10.5f;
        float drop = Math.min(2.5f, length * .125f);
        return saddle - 4 * t * (1 - t) * drop;
    }
}
