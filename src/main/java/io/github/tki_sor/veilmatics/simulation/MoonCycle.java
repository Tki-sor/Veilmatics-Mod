package io.github.tki_sor.veilmatics.simulation;

/// Ticks on the sky clock. The lit window is half-open: a step at dawn does not earn charge.
public final class MoonCycle {
    public static final int DAY = 24_000, OPEN = 13_000, CLOSE = 23_000;
    public static final int CAPACITY = 8, STEP = 10, READY = 4;
    public static final int RESONANCE_STEPS = 40, RESONANCE_TICKS = 20, STEPS_PER_PULSE = 5;
    public static final int PULSE_J = Electrical.STORAGE_STEP_J;

    private MoonCycle() {}

    public static boolean open(long clock) {
        long phase = Math.floorMod(clock, DAY);
        return phase >= OPEN && phase < CLOSE;
    }

    public static String time(int ticks) {
        int minute = Math.floorMod(ticks, DAY) * 60 / 1_000;
        int hour = (6 + minute / 60) % 24;
        return (hour < 10 ? "0" : "") + hour + ":" + (minute % 60 < 10 ? "0" : "") + minute % 60;
    }

    public static int cellChargeTicks() { return CAPACITY * STEP; }
    public static int cellsPerNight() { return (CLOSE - OPEN) / cellChargeTicks(); }
    public static int steelTicks(boolean upgraded) { return (upgraded ? 3 : READY + 1) * STEP; }
    public static int steelPerCellTicks(boolean upgraded) { return STEP + CAPACITY * steelTicks(upgraded); }
    public static int resonanceTicks(boolean powered) {
        return Math.ceilDiv(RESONANCE_STEPS, powered ? STEPS_PER_PULSE : 1) * RESONANCE_TICKS;
    }
    public static int resonanceJ() { return Math.ceilDiv(RESONANCE_STEPS, STEPS_PER_PULSE) * PULSE_J; }
}
