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
        return upgraded ? 2 + ((progress - 1) & 1) : PressRule.STEP_TICKS;
    }

    public static float extension(float from, int progress, float steps) {
        if (progress <= PressRule.EMPTY || progress > PressRule.READY || steps >= 2 || steps < 0) return 0;
        float target = switch (progress) {
            case 1, 8 -> .085f;
            case 2, 7 -> .32f;
            case 3, 6 -> .69f;
            case 4 -> .92f;
            case PressRule.HOT_FIRST_STROKE -> 1;
            default -> 0;
        };
        if (steps >= 1) return target * (1 - ease(steps - 1));
        return from + (target - from) * ease(steps);
    }

    /// Model pixels measured from the side of the bridge. The inner faces never meet, even at
    /// maximum impression. Drive both from the existing paid stroke, never from elapsed world time.
    public static final float WEDGE_SEAT = 3.37f;
    public static float wedgeTip(float extension) {
        return WEDGE_SEAT + 4.22f * extension;
    }

    private static float ease(float t) {
        return t * t * (3 - 2 * t);
    }
}
