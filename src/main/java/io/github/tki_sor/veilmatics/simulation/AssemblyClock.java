package io.github.tki_sor.veilmatics.simulation;

/// The clamp and finishing die split the work of a single bench. They
/// do not invent a second batch. A picker pays for BOTH halves of a trip.
public final class AssemblyClock {
    public static final int STEP_TICKS = 10;
    public static final int STEP_J = 500;
    public static final int BATCH_J = 4 * STEP_J;
    public static final int ARM_HALF_TICKS = 10;
    public static final int ARM_HALF_J = 200;

    private AssemblyClock() {}

    public static int cycleTicks(boolean paired) {
        return STEP_TICKS * (BATCH_J / STEP_J) / (paired ? 2 : 1);
    }
}
