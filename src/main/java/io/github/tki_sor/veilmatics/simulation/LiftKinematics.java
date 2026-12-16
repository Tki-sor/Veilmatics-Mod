package io.github.tki_sor.veilmatics.simulation;

/// Positions use the same block-height coordinates as ConveyorMotion.DECK.
/// A lift with a landing can stop below its crown beam. When no head accepts
/// the parcel, the next segment starts exactly at that same height.
public final class LiftKinematics {
    public static final float LIP = 11F / 16F;
    private LiftKinematics() {}

    public static float rise(float progress, boolean fromLanding, boolean toLanding) {
        float start = fromLanding ? LIP - 1F : 0F;
        return start + ((toLanding ? LIP : 1F) - start) * progress;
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
