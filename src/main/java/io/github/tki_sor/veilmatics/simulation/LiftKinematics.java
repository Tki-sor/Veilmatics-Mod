package io.github.tki_sor.veilmatics.simulation;

/// Hold the entire load in its own shaft, even under a solid chest.
/// The cell which accepted the paid stroke continues from the same lip.
public final class LiftKinematics {
    public static final float LIP = 9F / 16F;
    public static final float CLEARANCE = 6.75F / 16F;
    private LiftKinematics() {}

    public static float rise(float progress, boolean fromLip, boolean toLip) {
        float start = fromLip ? LIP - 1F : 0F;
        return start + ((toLip ? LIP : 1F) - start) * progress;
    }

    /// A belt feeds a stationary shoe. Seat the load only once centred.
    public static float seat(float progress) {
        float t = Math.clamp(progress * 2 - 1, 0, 1);
        return ConveyorMotion.DECK + (LIP - ConveyorMotion.DECK) * (t * t * (3 - 2 * t));
    }

    public static float receive(float progress, boolean incline) {
        float t = Math.clamp(progress * 2, 0, 1);
        return LIP - 1 + (1 - LIP + ConveyorMotion.DECK + (incline ? .5F : 0)) * t;
    }

    /// Clear the lower guide before tipping a tall parcel. Its rear upper
    /// corner would otherwise hit the low side of an inclined throat.
    public static float inclination(float progress) {
        float t = Math.clamp(progress * 4 - 1, 0, 1);
        return 45 * t * t * (3 - 2 * t);
    }

    /// Only a confirmed side transfer leaves the column. For the first part of
    /// the catch, a sliding fork and the parcel have the same displacement.
    public static float catchOffset(float progress) {
        return ConveyorMotion.position(progress, true, false) - .5F;
    }

    public static float forkHeight(float offset) {
        float p = Math.clamp((offset + .56F) / .56F, 0F, 1F);
        return LIP + (ConveyorMotion.DECK - LIP) * (p * p * (3F - 2F * p));
    }

    /// The carrier retracts below the grate after setting down the load.
    public static float returnStroke(float offset) {
        return Math.clamp(offset * 5, 0F, 1F);
    }
}
