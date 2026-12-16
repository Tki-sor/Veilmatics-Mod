package io.github.tki_sor.veilmatics.simulation;

/// A Pelton runner in a water main. Count only the head above the highest
/// delivery crest, in quarter blocks. One mB at four blocks pays at most
/// 1 J: at most half the work of a powered lift. No return to another reservoir.
public final class HeadDrop {
    public static final int TICKS = 10;
    public static final int MAX_PENSTOCK = 12;
    public static final int STROKE_MB = 500;
    public static final int CAPACITY_J = 4_000;
    public static final int MAX_STEPS = 16;
    public static final int RATED_W = STROKE_MB * Electrical.TICKS_PER_SECOND / TICKS;

    private HeadDrop() {}

    /// Height of the tank base above the top of the discharge line, in
    /// sixteenths. A pipe centre is at +8, the high saddle at +13.
    public static int steps(int totalMb, int delta16) {
        if (totalMb <= 0) return 0;
        double head = delta16 + 16 * TowerHead.surface(totalMb);
        return Math.clamp((long) Math.floor((head + 1e-9) / 4), 0, MAX_STEPS);
    }

    /// Integrate the exact falling surface across each threshold (including
    /// a tower course lip), not just the head at the start of the stroke.
    /// Search only when the two ends straddle a threshold.
    public static Stroke pass(int totalMb, int availableMb, int roomMb, int delta16) {
        int limit = Math.min(Math.min(totalMb, availableMb), Math.min(roomMb, STROKE_MB));
        int sent = 0, credit = 0;
        int first = steps(totalMb, delta16);
        int band = first;
        while (sent < limit && band > 0) {
            int end = limit;
            if (steps(totalMb - limit + 1, delta16) < band) {
                int lo = sent + 1, hi = limit;
                while (lo < hi) {
                    int mid = (lo + hi + 1) >>> 1;
                    if (steps(totalMb - mid + 1, delta16) < band) hi = mid - 1;
                    else lo = mid;
                }
                end = lo;
            }
            credit += (end - sent) * band;
            sent = end;
            band = steps(totalMb - sent, delta16);
        }
        return new Stroke(sent, credit, first);
    }

    public record Stroke(int movedMb, int sixteenths, int steps) {
        /// A full winding spills excess work. No power debt, no copy
        /// of the water, no fractional carry over a full winding.
        public int store(int oldJ, int remainder) {
            return Math.min(CAPACITY_J * MAX_STEPS,
                    Math.clamp(oldJ, 0, CAPACITY_J) * MAX_STEPS + Math.clamp(remainder, 0, MAX_STEPS - 1)
                    + sixteenths);
        }
    }
}
