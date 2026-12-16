package io.github.tki_sor.veilmatics.simulation;

/// Dimensions are in sixteenths of a block, relative to the swinging yoke.
/// The deck, not the item model, defines the clearance envelope of a span.
public final class GondolaRig {
    private GondolaRig() {}

    public static final float LANE = 3.625F;
    public static final float DRUM = 2.16F;
    public static final float REAR = -5.57F;
    public static final float SLACK = .38F;

    public record Mount(float scale, float pitch, float seat, int layers, float pitchZ) {
        private static final Mount EMPTY = new Mount(0, 0, 0, 0, 0);

        public float centre(int index) {
            return (index - (layers - 1) * .5F) * pitchZ;
        }
    }

    /// Turn the broad face towards the sides of the travelling carrier,
    /// not into the cable. A single sheet stands alone; a small stack shows
    /// up to three separated leaves. No multiplication of boxes or parcels.
    public static Mount saddle(double w, double h, double d, int count) {
        double face = Math.max(w, h);
        if (!Double.isFinite(w+h+d) || w < 0 || h < 0 || d < 0 || count <= 0
                || Math.max(face,d) < .001) return Mount.EMPTY;
        boolean flat = d < .45 * face;
        float angle = flat ? -46 : -9;
        int sheets = d < .14 * face ? Math.min(count, 3) : 1;
        double step = d + face * .045;
        double thickness = d + (sheets - 1) * step;
        double sin = -Math.sin(Math.toRadians(angle));
        double cos = Math.cos(Math.toRadians(angle));
        double height = h*cos + thickness*sin;
        double across = thickness*cos + h*sin;
        // The narrowest throat is between the inner edges of the brass
        // locks. Leave a small margin at the deck and under the crosshead.
        double size = Math.min(4.32 / Math.max(w, across), 5.85 / height);
        if (!Double.isFinite(size) || size <= 0) return Mount.EMPTY;
        return new Mount((float) size, angle, (float) (-9.94 + height * size * .5), sheets, (float) step);
    }

    /// Adjacent pieces compute identical end sections. Very long views need
    /// a sub-pixel guard; even there the wire stays inside the keeper.
    public static float thread(double rangeSquared) {
        float t = (float) Math.clamp((Math.sqrt(rangeSquared) - 15.) / 48., 0, 1);
        return .316F + .298F * t*t * (3 - 2*t);
    }
}
