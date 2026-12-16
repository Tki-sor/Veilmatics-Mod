package io.github.tki_sor.veilmatics.simulation.press;

/// The press reports completed steps, not an always-running motor.
/// A stopped ram finishes only the last paid stroke and springs back into the yoke.
public final class PressStroke {
    private PressStroke() {}

    /// Leave room for two ordinary five-tick strokes and update jitter.
    /// A finished plate awaiting collection is not a stopped ram.
    public static boolean still(int progress, long unchangedTicks) {
        return progress > PressRule.EMPTY && progress < PressRule.READY
                && unchangedTicks > PressRule.STEP_TICKS * 2L + 2;
    }

    public static int duration(int progress, boolean upgraded) {
        return PressRule.stepTicks(progress - 1, upgraded);
    }

    /// Contact heights, in model pixels. The indexed shapes are the *paid* final
    /// forms of the billet; the swage can approach but must not pass through one.
    public static float stockTop(int progress) {
        return switch (progress) {
            case 1, 2 -> 6.13f;
            case 3 -> 5.70f;
            case 4 -> 4.89f;
            case 5, 6, 7, 8 -> 4.50f;
            case PressRule.READY -> 4.55f;
            default -> 4;
        };
    }

    private static final float REST = 9.95f, AIR = .015f;
    private static final float STROKE = REST - stockTop(PressRule.HOT_FIRST_STROKE) - AIR;

    public static float dieY(float extension) {
        return REST - STROKE * extension;
    }

    /// Reach the final gauge partway through the fifth paid step, hold to
    /// the start of the next, then lift. No extra tick is charged for dwell.
    public static final float CONTACT_PHASE = .625f;
    private static final float RELEASE_PHASE = .125f;

    private static float target(int progress) {
        return switch (progress) {
            case 1 -> .215f; // feed and centre
            case 2, 3, 4 -> (REST - stockTop(progress) - AIR) / STROKE;
            case PressRule.HOT_FIRST_STROKE -> 1;
            case 6 -> .49f;
            case 7 -> .16f;
            case 8 -> .045f;
            default -> 0;
        };
    }

    /// The collar follows consecutive strokes. If drive is lost the die
    /// springs up but the unloaded pin sinks onto the baked inner plunger.
    public static float pilot(int progress, float offset, float depth, float steps) {
        if (steps <= 1) return Math.min(1f, depth + offset * (1 - ease(Math.clamp(steps * 2, 0f, 1f))));
        float start = target(progress);
        return start + (1 - start) * ease(Math.min(1, steps - 1));
    }

    public static float extension(float from, int progress, float steps) {
        if (progress <= PressRule.EMPTY || progress > PressRule.READY || steps >= 2 || steps < 0) return 0;
        float target = target(progress);
        if (steps >= 1) return target * (1 - ease(steps - 1));
        if (progress == PressRule.HOT_FIRST_STROKE) {
            if (steps >= CONTACT_PHASE) return target;
            steps /= CONTACT_PHASE;
        } else if (progress == PressRule.HOT_FIRST_STROKE + 1 && from > target) {
            if (steps <= RELEASE_PHASE) return from;
            // The spring breaks away briskly without snapping the previous pose.
            float remaining = (1 - steps) / (1 - RELEASE_PHASE);
            steps = 1 - remaining * remaining;
        }
        return from + (target - from) * ease(steps);
    }

    /// The static mesh is already the accepted new gauge. Show only the excess
    /// that is still trapped between that mesh and the moving die. Never add it
    /// back on a return stroke, a reload, or the shortcut from preheated stock.
    public static float crown(int progress, float extension, boolean compressing) {
        if (!compressing || progress < 3 || progress > PressRule.HOT_FIRST_STROKE) return 0;
        float oldHeight = stockTop(progress - 1);
        float height = Math.min(oldHeight, dieY(extension) - AIR);
        return Math.max(0, height - stockTop(progress));
    }

    /// Model pixels measured from the side of the bridge. The inner faces never meet, even at
    /// maximum impression. Drive both from the existing paid stroke, never from elapsed world time.
    public static final float WEDGE_SEAT = 3.37f;
    public static float wedgeTip(float extension) {
        // The bright pilot now occupies the centre; stay on the dark guide.
        return WEDGE_SEAT + 2.03f * extension;
    }

    private static float ease(float t) {
        return t * t * (3 - 2 * t);
    }
}
