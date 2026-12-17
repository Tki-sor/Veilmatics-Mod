package io.github.tki_sor.veilmatics.simulation;

/// Each lift stage carries one share of ore. The frames share a pressure pump,
/// while each settling tray returns a little more of the wash to the well.
public record HydraulicLift(int tiers, int trays, int weights) {
    public static final int HEIGHT = 4, REACH = 2, PER_TIER = 4 * REACH;
    public static final int PERIOD = 400, RETURN_MB = 100, SAVED_WATTS = 30;

    public HydraulicLift(int tiers, int trays) { this(tiers, trays, 0); }

    public HydraulicLift {
        if (tiers < 1 || tiers > HEIGHT || weights < 0 || weights > tiers * 4
                || trays < 0 || trays > capacity(tiers, weights))
            throw new IllegalArgumentException("invalid lift geometry");
    }

    /// Each counterweight uses one full arm of the mast instead of a pair of trays.
    public static int capacity(int tiers, int weights) { return tiers * PER_TIER - weights * REACH; }
    public int capacity() { return capacity(tiers, weights); }
    public int savedWatts() { return weights * SAVED_WATTS; }
    public int waterMb() { return tiers * 1_000 - trays * RETURN_MB; }
    public int watts() { return 800 + tiers * 200 - savedWatts(); }
    public int joules() { return watts() * (PERIOD / 20); }
    public int perMinute() { return tiers * (1_200 / PERIOD); }

    public int pack() { return tiers | trays << 3 | weights << 9; }
    public static HydraulicLift read(int code) { return new HydraulicLift(code & 7, (code >>> 3) & 63, (code >>> 9) & 31); }
}
