package io.github.tki_sor.veilmatics.simulation;

/// J and game ticks are authoritative. Watts describe the rate, not the size of a batch.
public final class Electrical {
    public static final int TICKS_PER_SECOND = 20;
    public static final int STORAGE_STEP_J = 4_000;
    public static final int VOLTAGE = 200;
    public static final int CABLE_A = 40;
    public static final int CABLE_W = CABLE_A * VOLTAGE;
    public static final int STEAM_BATCH_J = 8 * STORAGE_STEP_J;
    public static final int STEAM_W = CABLE_W;
    public static final int CELL_BATCH_J = 5 * STORAGE_STEP_J;
    public static final int CELL_W = CABLE_W;
    public static final int ACCUMULATOR_J = 8 * STORAGE_STEP_J;
    public static final int CAPACITOR_LIMIT = 16;
    public static final int CHARGE_W = 4_000;
    public static final int DISCHARGE_W = CABLE_W;
    public static final int ELECTROLYSIS_J = STORAGE_STEP_J;
    public static final int ASSEMBLY_J = STORAGE_STEP_J;
    public static final int WORKSHOP_TICKS = 2 * TICKS_PER_SECOND;
    public static final int PUMP_J = STORAGE_STEP_J;
    public static final int PUMP_J_PER_MB = PUMP_J / 1_000;
    public static final int PUMP_W = 1_000;
    public static final int MOTOR_J = STORAGE_STEP_J;
    public static final int SHAFT_J = 3_600;
    public static final int MOTOR_W = 900;
    public static final int MINE_W = 1_000;
    public static final int ROCK_W = 1_000;
    public static final int GROWTH_W = 800;
    public static final int HEATING_J = STORAGE_STEP_J;

    private Electrical() {}

    public static double seconds(int ticks) {
        return (double) ticks / TICKS_PER_SECOND;
    }

    public static double watts(double joules, int ticks) {
        return joules * TICKS_PER_SECOND / ticks;
    }

    public static int workshopTicks(boolean boosted) {
        return boosted ? WORKSHOP_TICKS / 2 : WORKSHOP_TICKS;
    }

    public static int workshopWatts(boolean boosted) {
        return (int) watts(ELECTROLYSIS_J, workshopTicks(boosted));
    }

    public static int windCycleTicks(boolean raining) {
        return windCycleTicks(raining, false);
    }

    public static int windCycleTicks(boolean raining, boolean wide) {
        return TICKS_PER_SECOND * (raining ? 6 : 8) / (wide ? 4 : 1);
    }

    /// Give the final joules to real half-second windows rather than discarding
    /// the fractional part of every rainy step.
    public static int windStepJ(long now, boolean raining, boolean wide) {
        int count = windCycleTicks(raining, wide) / PowerWindow.TICKS;
        int index = (int) ((now / PowerWindow.TICKS) % count);
        return STORAGE_STEP_J * (index + 1) / count - STORAGE_STEP_J * index / count;
    }

    public static int windWatts(boolean raining) {
        return windWatts(raining, false);
    }

    public static int windWatts(boolean raining, boolean wide) {
        return (int) watts(STORAGE_STEP_J, windCycleTicks(raining, wide));
    }
}
