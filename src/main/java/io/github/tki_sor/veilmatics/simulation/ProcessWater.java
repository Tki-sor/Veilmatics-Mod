package io.github.tki_sor.veilmatics.simulation;

/// All fluid amounts are measured in millibuckets, times in game ticks.
public final class ProcessWater {
    /// The standing column and the delivery stroke must agree on the largest valid line.
    public static final int PIPE_LIMIT = 64;
    public static final int BUCKET_MB = 1_000;
    public static final int CANISTER_MB = 4 * BUCKET_MB;
    public static final int CAPACITY_MB = 4 * BUCKET_MB;
    public static final int ELECTROLYSIS_MB = BUCKET_MB / 4;
    public static final int QUENCH_MB = BUCKET_MB / 4;
    public static final int QUENCH_LAVA_MB = BUCKET_MB;
    public static final int TEMPER_MB = BUCKET_MB;
    public static final int STEAM_MB = BUCKET_MB;
    public static final int PUMP_MB = BUCKET_MB;
    public static final int PUMP_TICKS = 80;
    public static final int RESERVE_MB = 16 * BUCKET_MB;
    public static final int EMERGENCY_MB = BUCKET_MB;
    public static final int EMERGENCY_TICKS = Electrical.TICKS_PER_SECOND;
    public static final int LOW_MARK_MB = BUCKET_MB;

    private ProcessWater() {}
}
