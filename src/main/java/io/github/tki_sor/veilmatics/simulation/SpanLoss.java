package io.github.tki_sor.veilmatics.simulation;

/// One overhead span between two independent local buses. A mast pays one
/// four-hundredth of each incoming joule per block between the two sockets.
/// Only the unpaid fraction of a loss is carried; it is never usable energy.
public final class SpanLoss {
    public static final int MIN = 2;
    public static final int MAX = 32;
    public static final int SCALE = 400;

    private SpanLoss() {}

    /// Smallest physical input that can meet this dispatch. A 4 kJ gross
    /// ceiling is applied here, before bidding at the remote source.
    public static int request(int wantedJ, int length, int debt) {
        if (wantedJ <= 0 || length < MIN || length > MAX) return 0;
        int wanted = Math.min(wantedJ, PowerWindow.LINE_J);
        return Math.min(PowerWindow.LINE_J, 1 + ((wanted - 1) * SCALE + debt) / (SCALE - length));
    }

    public static int output(int paidJ, int length, int debt) {
        return paidJ - (paidJ * length + debt) / SCALE;
    }

    public static int remainder(int paidJ, int length, int debt) {
        return (paidJ * length + debt) % SCALE;
    }

    public static int ceilingW(int length) {
        return Electrical.CABLE_W * (SCALE - length) / SCALE;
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
