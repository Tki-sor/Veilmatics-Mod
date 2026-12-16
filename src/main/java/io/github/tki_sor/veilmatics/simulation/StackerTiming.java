package io.github.tki_sor.veilmatics.simulation;

/// A counterweighted lift pays for a guided stroke, not for the number of
/// items on the forks. Pairing put-away and collection shares a return trip.
public final class StackerTiming {
    private StackerTiming() {}

    public static final int FLOORS = 8;
    public static final int LOT = 16;
    public static final int STEP_TICKS = 10;
    public static final int STEP_J = 200;

    /// The same gentle start and brake on the workshop carriage and in the cross-section.
    public static float travel(float age) {
        age = Math.clamp(age, 0F, 1F);
        return age < .1F ? age * age / .18F : age > .9F
                ? 1 - (1 - age) * (1 - age) / .18F : (age - .05F) / .9F;
    }

    public static int roundTripTicks(int floor) {
        return 2 * STEP_TICKS * Math.clamp(floor, 1, FLOORS);
    }

    public static int roundTripJ(int floor) {
        return 2 * STEP_J * Math.clamp(floor, 1, FLOORS);
    }
}
