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

    /// Leave the midline clear when the two baskets pass. The previous
    /// bloom could straddle the opposite lane and darken a receiver twice.
    public static double basketWidth(double height) {
        return Math.min(GondolaRig.LANE / 16d, edge(3.34 / 16d, height));
    }

    /// The topmost box in a stair or girder is not necessarily a usable
    /// plane. Fade unreliable slivers instead of drawing a dark square
    /// over the open space. A full receiver at a tile seam stays full.
    public static int supported(int ink, double topArea, double patchArea) {
        if (patchArea <= 0 || topArea <= 0) return 0;
        double fraction = Math.min(1, topArea / patchArea);
        return (int) Math.round(ink * fraction * fraction * (3 - 2 * fraction));
    }

    public static int ink(double height, double distance, boolean loaded) {
        if (height < -.04 || height >= MAX_DROP || distance >= 64) return 0;
        double fall = 1 / (1 + .055 * Math.max(0, height));
        double horizon = Math.min(Math.clamp((MAX_DROP - height) * .25, 0, 1),
                Math.clamp((64 - distance) / 16, 0, 1));
        return (int) Math.round((loaded ? 94 : 67) * fall * horizon);
    }
}
