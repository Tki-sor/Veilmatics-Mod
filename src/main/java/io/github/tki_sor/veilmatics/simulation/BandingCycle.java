package io.github.tki_sor.veilmatics.simulation;

/// Both directions take a clamp and a release, irrespective of lot size.
/// Counts round-trip as actual quantities; only the unfiltered dial uses powers of two.
public final class BandingCycle {
    public static final int TICKS = 10;
    public static final int STEP_J = 500;
    public static final int CYCLE_J = 2 * STEP_J;
    public static final int CYCLE_TICKS = 2 * TICKS;
    public static final int DEFAULT = 8;

    private BandingCycle() {}

    public static int count(int requested) { return Math.clamp(requested, 2, 64); }

    public static int next(int lot) {
        return lot >= 64 ? 2 : Integer.highestOneBit(Math.max(1, lot)) * 2;
    }
}
