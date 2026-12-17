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

    /// Read the last paid interval. Allow a still-working client lamp to
    /// bridge a packet arriving a frame or two behind the client clock.
    /// This never advances motion, grants work or changes server metering.
    public static boolean indicated(long age, boolean awaitingSample) {
        return age >= 0 && age < STEP_TICKS + (awaitingSample ? 2 : 0);
    }

    /// Two 200 J half-strokes, simultaneous only on a straight twin head.
    public static int armTicks(boolean inlineTwin) { return ARM_HALF_TICKS * (inlineTwin ? 1 : 2); }
    public static int armWatts(boolean inlineTwin) {
        return 2 * ARM_HALF_J * 20 / armTicks(inlineTwin);
    }

    /// Rail shuttles depart together; the longest involved leg sets the
    /// pickup delay. A local order never waits on an unused branch.
    public static int pickupTicks(int distance) {
        return STEP_TICKS * Math.ceilDiv(Math.max(0, distance), 5);
    }

    /// An open warehouse takes the whole stack during the last paid stroke.
    /// An adjacent belt takes one item there and one per unpaid step after it.
    /// No fresh blank fits the die until the last remaining unit has left.
    public static int dispatchTicks(boolean paired, int batch, boolean toBelt) {
        return cycleTicks(paired) + (toBelt ? Math.max(0, batch - 1) * STEP_TICKS : 0);
    }

    public static int cycleTicks(boolean paired) {
        return STEP_TICKS * (BATCH_J / STEP_J) / (paired ? 2 : 1);
    }
}
