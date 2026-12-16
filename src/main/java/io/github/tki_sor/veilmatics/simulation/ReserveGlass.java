package io.github.tki_sor.veilmatics.simulation;

/// One free surface for the sight glass, tank window and reserve marker.
/// A horizontal connection can wet the next span only above its inner lip.
public final class ReserveGlass {
    public static final float RADIUS = .09f;
    public static final float CREST = 5f / 16;
    private static final double BASE = .128, RISE = .744;
    private static final int STEP_MB = ProcessWater.BUCKET_MB / 4;

    private ReserveGlass() {}

    public static double surface(int waterMb) {
        return BASE + RISE * waterMb / ProcessWater.RESERVE_MB;
    }

    public static float height(float fill) {
        return (float) (BASE + RISE * fill);
    }

    /// Equality only touches the sill. There is no cross-section to fill yet.
    public static boolean clears(float head, boolean over) {
        return head > (over ? CREST : 0) - RADIUS;
    }

    private static int band(int waterMb) {
        double head = surface(waterMb) - .5;
        if (head <= -RADIUS) return -1;
        // Only one extra report at the crest; the lower lip already has quarter buckets.
        if (head >= RADIUS) return head <= CREST - RADIUS ? Integer.MAX_VALUE : Integer.MAX_VALUE - 1;
        return waterMb / STEP_MB;
    }

    /// Keep bucket-sized tank updates outside the narrow bore. Inside, report
    /// quarter buckets plus both lip crossings, even if a partial stroke moved 1 mB.
    public static boolean changed(int before, int after) {
        return before / ProcessWater.BUCKET_MB != after / ProcessWater.BUCKET_MB
                || (before == 0) != (after == 0) || band(before) != band(after);
    }
}
