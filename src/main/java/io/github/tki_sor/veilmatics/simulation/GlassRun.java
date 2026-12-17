package io.github.tki_sor.veilmatics.simulation;

/// One furnace, two deliveries. A free pour cools in a mold. A roller
/// stretches the same charge into eight blanks; each open length of table
/// takes some of the heat off the spray bar, down to one minimum rinse.
public final class GlassRun {
    public static final int LIMIT = 8;
    public static final int SAND = 4, BLOCKS = 4, PLATES = 8, BANDS = 4, PIPES = 32;
    public static final int WATTS = 4000, CYCLE = 6 * Electrical.TICKS_PER_SECOND;
    public static final int WORK_J = WATTS * CYCLE / Electrical.TICKS_PER_SECOND;
    /// Bits 0..2 are the mill program and its end-of-batch latch.
    public static final int MOLD = 1, SHEET = 2;
    private GlassRun() {}

    public static boolean tubes(int program) { return (program & (MOLD | SHEET)) == (MOLD | SHEET); }

    public static int water(int rollers) {
        return rollers <= 0 ? 0 : Math.max(1, 5 - rollers) * (ProcessWater.BUCKET_MB / 4);
    }

    /// The kiln transmits its actual paid path on its normal status update.
    /// There is no renderer ticker or progress packet on individual rolls.
    /// A path includes both the inlet and the final delivery direction.
    public static int shape(int rollers, int path) {
        return (rollers > 0 ? SHEET : MOLD) | rollers << 3 | path << 7;
    }

    public static int rollers(int program) {
        return Math.min(LIMIT, program >>> 3 & 15);
    }

    public static int heading(int program, int step) {
        return program >>> (7 + 2 * step) & 3;
    }
}
