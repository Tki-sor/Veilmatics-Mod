package io.github.tki_sor.veilmatics.simulation;

/// The support column of the actual moving body, not its last dispatch
/// point. Keep world X/Z as doubles to avoid slipping a cell at the border.
public final class SuspendedFoot {
    public static final int MAX_DROP = 28;
    public static final double EDGE = .495;
    private static final double WALK = 10.5 / 16;

    private SuspendedFoot() {}

    public static double underBasket(double along, double angle) {
        // PoseStack rotates about the top grip, so +pitch moves the base
        // towards -Z in local coordinates.
        return along - WALK * Math.sin(Math.toRadians(angle));
    }

    public static double keel(double eye, double angle) {
        return eye - (11 / 16d) * Math.cos(Math.toRadians(angle));
    }

    /// A penumbra widens slightly above a deep ravine, but never far
    /// enough to turn a single landing mark into a third terrain column.
    public static double edge(double width, double height) {
        return Math.min(EDGE, width + .034 * Math.sqrt(Math.max(0, height)));
    }

    public static int ink(double height, double distance, boolean loaded) {
        if (height < -.04 || height >= MAX_DROP || distance >= 64) return 0;
        double fall = 1 / (1 + .055 * Math.max(0, height));
        double horizon = Math.min(Math.clamp((MAX_DROP - height) * .25, 0, 1),
                Math.clamp((64 - distance) / 16, 0, 1));
        return (int) Math.round((loaded ? 113 : 77) * fall * horizon);
    }
}
