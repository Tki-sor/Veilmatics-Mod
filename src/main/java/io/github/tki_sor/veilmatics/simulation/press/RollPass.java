package io.github.tki_sor.veilmatics.simulation.press;

import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.Electrical;

/// The belt escapement indexes a work roll twice, independently of how
/// long the exit remains blocked. A brownout can split either index.
public final class RollPass {
    private RollPass() {}

    public static final int INDEX_J = 500;
    public static final int WORK_J = 2 * INDEX_J;

    public static int request(int paid) {
        return Math.min(INDEX_J, WORK_J - Math.clamp(paid, 0, WORK_J));
    }

    public static int ticks(boolean fast) {
        return 2 * BeltTransfer.stepTicks(fast);
    }

    /// With one belt between stocked storage and a free exit, pickup occupies
    /// a separate operation. The two paid indexes are processing, not pickup.
    public static int cribTicks(boolean fast) {
        return BeltTransfer.stepTicks(fast) + ticks(fast);
    }

    public static int cribOutput(boolean fast) {
        return 60 * Electrical.TICKS_PER_SECOND / cribTicks(fast);
    }

    public static int indexedJ(double phase) {
        return phase >= 2.0 / 3 ? WORK_J : phase >= 1.0 / 3 ? INDEX_J : 0;
    }

    /// Peak in the grid's half-second window, not instantaneous joules
    /// purchased again. A 4-tick belt can index three times in that window.
    public static int windowJ(boolean fast) {
        return Math.ceilDiv(Electrical.TICKS_PER_SECOND / 2, BeltTransfer.stepTicks(fast)) * INDEX_J;
    }

    public static int ratedW(boolean fast) {
        return 2 * windowJ(fast);
    }

    public static int meanW(boolean fast) {
        return WORK_J * Electrical.TICKS_PER_SECOND / ticks(fast);
    }
}
