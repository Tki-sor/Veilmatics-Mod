package io.github.tki_sor.veilmatics.simulation;

/// The sluice counts productive steps, not real time. A blocked outlet, stopped
/// stream or redstone hold cannot advance the sediment sequence.
public final class WashSchedule {
    public static final int STEPS = 20;
    public static final int IRON_STEPS = 3;
    public static final int LOTS = IRON_STEPS + 1;
    public static final int SIFT_SECONDS = 3;
    public static final int LOT_TICKS = STEPS * Electrical.TICKS_PER_SECOND;
    public static final int ROUND_TICKS = LOTS * LOT_TICKS;
    public static final int SIFT_TICKS = LOT_TICKS * SIFT_SECONDS;

    private WashSchedule() {}

    public static int period(boolean sifting) {
        return Electrical.TICKS_PER_SECOND * (sifting ? SIFT_SECONDS : 1);
    }

    public static boolean copper(int index) { return index == IRON_STEPS; }

    /// The last instant of a scrub belongs to the lot that just finished.
    public static int lot(double phase) {
        return Math.clamp((int) Math.floor(phase * LOTS), 0, LOTS - 1);
    }
}
