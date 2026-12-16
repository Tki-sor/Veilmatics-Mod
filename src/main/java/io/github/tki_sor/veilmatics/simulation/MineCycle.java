package io.github.tki_sor.veilmatics.simulation;

/// A haul draws a full cycle even when only part of its usual grade remains.
/// The rear shaft selects another seam; it is not a second simultaneous drill.
public record MineCycle(int grade, int remaining) {
    public static final int MAX_GRADE = 3;
    public static final int TICKS = 80;
    public static final int ENERGY_J = Electrical.STORAGE_STEP_J;
    public static final int SHAFT_COUNT = 2;
    public static final int MAIN_NUGGETS = 6;
    public static final int SECONDARY_NUGGETS = 2;

    public MineCycle {
        if (grade < 1 || grade > MAX_GRADE || remaining < 0)
            throw new IllegalArgumentException("Invalid seam sample");
    }

    public static int shafts(boolean rear) {
        return rear ? 2 * SHAFT_COUNT + 1 : SHAFT_COUNT;
    }

    public int batchSize() { return Math.min(grade, remaining); }
    public int batchesLeft() { return Math.ceilDiv(remaining, grade); }
    public int mainNuggets() { return batchSize() * MAIN_NUGGETS; }
    public int secondaryNuggets() { return batchSize() * SECONDARY_NUGGETS; }
}
