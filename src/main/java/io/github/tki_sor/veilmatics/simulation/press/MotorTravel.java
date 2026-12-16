package io.github.tki_sor.veilmatics.simulation.press;

/// The motor carries eighteen indexed detents per 4 kJ charge. A normal press
/// consumes two per stroke, an upgraded press or a lift consumes one.
public final class MotorTravel {
    public static final int STEPS = PressRule.READY * 2;
    public static final int REST_TICKS = 3;

    private MotorTravel() {}

    /// Zero means placement, a repeated snapshot or an unverified state jump.
    public static int spent(int before, int after) {
        return spent(before, after, false);
    }

    /// Two subscribed outlets may consume two indexed strokes before
    /// the next block-state sync. Never widen the limit on plain shafts.
    public static int spent(int before, int after, boolean paired) {
        if (before < 0 || after < 0 || before >= STEPS || after >= STEPS) return 0;
        int n = Math.floorMod(before - after, STEPS);
        return n <= (paired ? 4 : 2) ? n : 0;
    }

    public static float duration(int spent) {
        return Math.min(2, spent) * (PressRule.STEP_TICKS * .5f);
    }

    /// Use remaining work as the index, not wall time or frame count. Rolling
    /// over the charge boundary still turns in the same direction.
    public static float degrees(int before, int spent, float age) {
        float progress = spent > 0 ? Math.clamp(age / duration(spent), 0f, 1f) : 0;
        return (STEPS - before + spent * progress) * (360f / STEPS);
    }

    /// The charge arrives at the start of a stroke. On a one-step rollover a normal
    /// press can start from nineteen, but never carries more than seventeen at rest.
    public static float rack(int after, int spent, float age) {
        float portion = spent > 0 ? Math.clamp(1 - age / duration(spent), 0f, 1f) : 0;
        return Math.clamp((after + spent * portion) / STEPS, 0f, 1f);
    }

    public static float engagement(float from, int spent, float age) {
        if (spent == 0 || age < 0) return 0;
        if (age <= duration(spent)) return from + (1 - from) * Math.min(1, age);
        float elapsed = (age - duration(spent)) / REST_TICKS;
        return Math.max(0, 1 - elapsed * elapsed);
    }
}
