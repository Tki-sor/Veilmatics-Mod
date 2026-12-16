package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.RopeSpan;

import java.util.concurrent.atomic.AtomicReferenceArray;

/// The two strands follow the same fixed centre-line between the drums.
/// Only perspective width, light and floor cutaways depend on the view.
/// No world, station, render state or mesh is retained here.
final class RopeProfile {
    private static final int LENGTHS = RopeSpan.MAX_RUN + 1;
    private static final int GRADES = 2 * RopeSpan.MAX_RISE + 1;
    private static final int LEGACY = RopeSpan.MAX_MAST + 1;
    private static final AtomicReferenceArray<RopeProfile> PROFILES =
            new AtomicReferenceArray<>((LEGACY + 1) * GRADES * LENGTHS);

    private final float[] z, y, slope, normal;

    static RopeProfile of(RopeSpan span) {
        // Rise already measures the difference in eye heights. The remote
        // tower's footing does not change the shape seen from the drive.
        int eye = span.legacy() ? LEGACY : span.near();
        int key = (eye * GRADES + span.rise() + RopeSpan.MAX_RISE) * LENGTHS + span.run();
        var profile = PROFILES.get(key);
        if (profile != null) return profile;
        profile = new RopeProfile(span);
        return PROFILES.compareAndSet(key, null, profile) ? profile : PROFILES.get(key);
    }

    private RopeProfile(RopeSpan span) {
        int main = 7 + span.run() / 3;
        int segments = main + 2;
        z = new float[segments + 1];
        y = new float[segments + 1];
        slope = new float[segments];
        normal = new float[segments];
        y[0] = (float) span.height(0) * 16;
        for (int i = 0; i < segments; i++) {
            double d = i > main ? span.run() : RopeSpan.LEAD + i * (span.run() - 2 * RopeSpan.LEAD) / main;
            z[i + 1] = (float) d * 16;
            y[i + 1] = (float) span.height(d) * 16;
            slope[i] = (y[i + 1] - y[i]) / (z[i + 1] - z[i]);
            normal[i] = inverseLength(slope[i]);
        }
    }

    static float inverseLength(float grade) { return (float) (1 / Math.sqrt(1 + grade * grade)); }
    int segments() { return slope.length; }
    float z(int knot) { return z[knot]; }
    float y(int knot) { return y[knot]; }
    float slope(int segment) { return slope[segment]; }
    float normal(int segment) { return normal[segment]; }
}
