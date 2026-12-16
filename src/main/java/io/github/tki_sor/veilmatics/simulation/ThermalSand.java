package io.github.tki_sor.veilmatics.simulation;

/// A grain represents one fifth of the heat to evaporate one mB. Keeping
/// the remainder here, even across saves, makes tiny sunset inputs useful
/// without rounding every trickle up to a whole unit of steam.
public final class ThermalSand {
    public static final int RECEIVE = 80, RELEASE = 64;
    public static final int CHARGE = 4, COST = 5;
    public static final int CAPACITY = 8_000 * COST;

    private ThermalSand() {}

    /// Positive: spare incident light accepted. Negative: water the store
    /// can now vaporise. A single pass can never pay for both operations.
    public static int exchange(int grains, int spare, int need, boolean permitted) {
        if (grains < 0 || grains > CAPACITY) return 0;
        if (spare > 0) return Math.min(Math.min(RECEIVE, spare), (CAPACITY - grains) / CHARGE);
        return permitted && need > 0 ? -Math.min(Math.min(RELEASE, need), grains / COST) : 0;
    }

    public static int after(int grains, int move) {
        return grains + move * (move < 0 ? COST : CHARGE);
    }

    public static int energyJ(int grains) {
        return (grains / COST) * SolarArc.J_PER_MB;
    }

    public static int analog(int grains) {
        if (grains < COST) return 0;
        if (CAPACITY - grains < CHARGE) return 15;
        return 1 + 14 * grains / CAPACITY;
    }
}
