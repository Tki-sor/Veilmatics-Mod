package io.github.tki_sor.veilmatics.simulation;

/// A cell pays in discrete windows. Animate only already-paid work. A successful
/// delivery resets the charge to zero and gives its final window to the ejector.
/// No wall-clock or per-observer start time: joining mid-cycle shows the same plate.
public final class CellMotion {
    private CellMotion() {}

    public static float phase(boolean active, boolean boosted, int storedJ, long sinceSample, float partialTick) {
        if (!active) return 0;
        int period = Electrical.workshopTicks(boosted);
        float covered = storedJ == 0 ? 1 : Math.clamp(storedJ / (float) Electrical.ELECTROLYSIS_J, 0, 1);
        float slice = Math.min(covered, PowerWindow.TICKS / (float) period);
        float elapsed = Math.clamp((sinceSample + partialTick) / PowerWindow.TICKS, 0f, 1f);
        return Math.clamp(covered - (1 - elapsed) * slice, 0f, 1f);
    }

    public static float stroke(float phase) {
        return eased(phase, .10f, .28f) - eased(phase, .66f, .82f);
    }

    public static float current(float phase) {
        return eased(phase, .18f, .28f) - eased(phase, .66f, .78f);
    }

    public static float eject(float phase) { return eased(phase, .73f, .97f); }

    public static float surface(float level) {
        return level <= 0 ? 3.55f : 3.74f + 5.34f * Math.clamp(level, 0f, 1f);
    }

    public static float eased(float t, float from, float to) {
        float p = Math.clamp((t - from) / (to - from), 0, 1);
        return p * p * (3 - 2 * p);
    }
}
