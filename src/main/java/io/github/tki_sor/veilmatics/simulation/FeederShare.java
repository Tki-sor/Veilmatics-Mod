package io.github.tki_sor.veilmatics.simulation;

/// A governor has no energy store. The copper rating is a ceiling, not a request.
public final class FeederShare {
    public static final int NOTCH_W = 1000;
    public static final int LAST = Electrical.CABLE_W / NOTCH_W;
    public static final int DIAL = 4;
    public static final int PROTECTED = 1;

    private FeederShare() {}

    public static int setting(int current, boolean reverse) {
        return Math.floorMod(current - 1 + (reverse ? -1 : 1), LAST) + 1;
    }

    public static int limitJ(int notch) {
        return notch * NOTCH_W * PowerWindow.TICKS / Electrical.TICKS_PER_SECOND;
    }

    /// A nonzero reading raises the first vane. The three remaining vanes show
    /// the quarter, half and three-quarter thresholds of the effective limit.
    public static int load(int watts, int notch) {
        int full = notch * NOTCH_W;
        return Math.clamp((watts * DIAL + full - 1) / full, 0, DIAL);
    }

    public static int signal(int load) {
        return Math.min(15, 4 * load);
    }
}
