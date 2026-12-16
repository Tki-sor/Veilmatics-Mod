package io.github.tki_sor.veilmatics.simulation;

/// The motor is frequently out of frame while the hoist and the loaded
/// end are directly under the cursor. Measure the closest point on the
/// working span. This does not inspect or force the other end's chunk.
public final class FreightSight {
    public static final int NORMAL_SPAN = 64;
    public static final int FOLLOW_HOIST = 52;
    // Show one true item through the full planning boom. Outside the
    // working site retain only the silhouettes of occupied carriers.
    public static final int READ_LOAD = 80;

    private FreightSight() {}

    public static boolean visible(double x, double y, double z, int dx, int dy, int dz, boolean plan) {
        double norm = dx * dx + dy * dy + dz * dz;
        if (norm > 0) {
            double u = Math.clamp((x * dx + y * dy + z * dz) / norm, 0., 1.);
            x -= dx * u;
            y -= dy * u;
            z -= dz * u;
        }
        // A 72-block planning boom can see the opposite quay even on
        // ultrawide displays. Keep the ordinary view's 64-block falloff.
        int limit = plan ? 96 : NORMAL_SPAN;
        return x * x + y * y + z * z < limit * limit;
    }

    /// On the horizon the top of a steel rope can be narrower than a pixel.
    /// Graduate the bright shoulder onto its sides, never moving the contact
    /// line, growing past the guide slot, or drawing through terrain.
    public static int shoulder(float gauge, boolean upper) {
        float b = Math.clamp((gauge - .332F) / .208F, 0, 1);
        float t = upper ? b : b * .12F;
        return 0xFF475F79 + (Math.round(137 * t) << 16) + (Math.round(131 * t) << 8) + Math.round(99 * t);
    }
}
