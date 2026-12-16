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
        return saddle(w, h, d, count, false);
    }

    public static Mount saddle(double w, double h, double d, int count, boolean upright) {
        double face = Math.max(w, h);
        if (!Double.isFinite(w+h+d) || w < 0 || h < 0 || d < 0 || count <= 0
                || Math.max(face,d) < .001) return Mount.EMPTY;
        boolean flat = !upright && d < .45 * face;
        float angle = flat ? -46 : -9;
        int sheets = flat && d < .14 * face ? Math.min(count, 3) : 1;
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

    /// Only the four-tick loading stroke uses this pose. A tall block standing
    /// on the pan is squeezed vertically, not tipped onto its cable socket.
    /// Rotating width × depth first and fitting the *rotated* footprint keeps
    /// the corners between the uprights all the way into the basket.
    public record Loading(float yaw, float pitch, float x, float y, float z, float centre) {}

    public static Loading loading(Mount mount, double width, double height, double depth,
                                  boolean upright, float tray, float fromYaw, float t) {
        boolean stands = upright || ConveyorMotion.laidFlat(width, height, depth);
        double across = Math.min(9, tray / Math.max(.001, Math.max(width, stands ? depth : height)));
        double vertical = Math.min(across, CableFeed.HEADROOM / Math.max(.001, stands ? height : depth));
        float pitch = (stands ? 0 : -90) * (1 - t) + mount.pitch * t;
        float yaw = fromYaw * (1 - t) + 90 * t;
        double size = across * (1 - t) + mount.scale * t;
        double lift = vertical * (1 - t) + mount.scale * t;
        double sy = stands ? lift : size;
        double sz = stands ? size : lift;
        double stack = (depth + (mount.layers - 1) * mount.pitchZ * t) * sz;
        double arm = Math.toRadians(pitch), turn = Math.toRadians(yaw);
        double sin = Math.abs(Math.sin(arm)), cos = Math.abs(Math.cos(arm));
        double rise = height * sy * cos + stack * sin;
        double reach = height * sy * sin + stack * cos;
        double beam = width * size;
        sin = Math.abs(Math.sin(turn));
        cos = Math.abs(Math.cos(turn));
        double diagonal = Math.max(beam * cos + reach * sin, beam * sin + reach * cos);
        double throat = tray * (1 - t) + CableFeed.OPENING * t;
        double headroom = CableFeed.HEADROOM * (1 - t) + 5.85 * t;
        double fit = Math.min(1, Math.min(headroom / Math.max(.001, rise), throat / Math.max(.001, diagonal)));
        return new Loading(yaw, pitch, (float) (size * fit), (float) (sy * fit), (float) (sz * fit),
                (float) (rise * fit * .5));
    }

    /// Adjacent pieces compute identical end sections. Very long views need
    /// a sub-pixel guard; even there the wire stays inside the keeper.
    public static float thread(double rangeSquared) {
        float t = (float) Math.clamp((Math.sqrt(rangeSquared) - 15.) / 48., 0, 1);
        return .316F + .298F * t*t * (3 - 2*t);
    }
}
