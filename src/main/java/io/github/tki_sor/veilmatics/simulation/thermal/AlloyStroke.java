package io.github.tki_sor.veilmatics.simulation.thermal;

/// Choreography of one already committed stroke. Position follows the actual
/// workpiece index, not time since placement or a speculative recipe duration.
public final class AlloyStroke {
    private AlloyStroke() {}

    public static float travel(boolean running, float elapsedTicks) {
        if (!running) return 1;
        float t = Math.clamp(elapsedTicks / AlloyFurnaceRule.STEP_TICKS, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /// The billet enters from the rear, then slows as it reaches the cooling bed.
    /// The final quench takes it straight off the bed; progress zero has no billet.
    public static float centre(int step, float stroke) {
        if (step <= 0 || step >= AlloyFurnaceRule.STEPS) return -1;
        float phase = (step - 1 + Math.clamp(stroke, 0, 1)) / (AlloyFurnaceRule.STEPS - 1);
        return 13.5F - 11 * phase * (1.5F - .5F * phase);
    }

    /// The receipt starts at the last occupied roller, not at an empty phase zero.
    public static float delivery(boolean quenched, float stroke) {
        int steps = quenched ? AlloyFurnaceRule.STEPS / 2 : AlloyFurnaceRule.STEPS;
        float origin = centre(steps - 1, 1);
        return origin - (origin + 1.9375f) * Math.clamp(stroke, 0f, 1f);
    }

    public static float die(int step, boolean running, float stroke) {
        if (!running || step != 2 && step != 3) return 0;
        return 4 * stroke * (1 - stroke);
    }

    /// The water mark denotes only a completed quench, never a dry stroke or a paused line.
    public static float mist(boolean quenched, float stroke) {
        return quenched && stroke > 0 && stroke < 1 ? 4 * stroke * (1 - stroke) : 0;
    }
}
