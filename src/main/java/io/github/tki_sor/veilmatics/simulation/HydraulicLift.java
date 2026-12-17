package io.github.tki_sor.veilmatics.simulation;

/// Each lift stage carries one share of ore. The frames share a pressure pump,
/// while each settling tray returns a little more of the wash to the well.
public record HydraulicLift(int tiers, int trays) {
    public static final int HEIGHT = 4, REACH = 2, PER_TIER = 4 * REACH;
    public static final int PERIOD = 400, RETURN_MB = 100;

    public HydraulicLift {
        if (tiers < 1 || tiers > HEIGHT || trays < 0 || trays > tiers * PER_TIER)
            throw new IllegalArgumentException("invalid lift geometry");
    }

    public int waterMb() { return tiers * 1_000 - trays * RETURN_MB; }
    public int watts() { return 800 + tiers * 200; }
    public int joules() { return watts() * (PERIOD / 20); }
    public int perMinute() { return tiers * (1_200 / PERIOD); }

    public int pack() { return tiers | trays << 3; }
    public static HydraulicLift read(int code) { return new HydraulicLift(code & 7, (code >>> 3) & 63); }
}
