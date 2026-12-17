package io.github.tki_sor.veilmatics.simulation;

/// A rinse is single-use until its recovered portion has actually been powered
/// back through the still. Even a tall column has a non-zero blowdown.
public final class Reflux {
    public static final int SECTIONS = 24, REACH = 8, TIERS = 3;
    public static final int HOLD_MB = 4 * ProcessWater.BUCKET_MB;
    public static final int STROKE_MB = ProcessWater.BUCKET_MB / 4;
    public static final int RATE_MB = STROKE_MB * Electrical.TICKS_PER_SECOND / PowerWindow.TICKS;
    public static final int J_PER_MB = 2 * Electrical.PUMP_J_PER_MB;
    public static final int POWER_W = J_PER_MB * RATE_MB;

    private Reflux() {}

    public static int percent(int tiers) {
        return tiers <= 0 ? 0 : 20 * (1 + Math.min(tiers, TIERS));
    }

    public static int capture(int spentMb, int tiers, int pendingMb) {
        int room = HOLD_MB - Math.clamp(pendingMb, 0, HOLD_MB);
        return Math.clamp((long) spentMb * percent(tiers) / 100, 0, room);
    }

    public static int stroke(int pendingMb, int roomMb) {
        return Math.max(0, Math.min(STROKE_MB, Math.min(pendingMb, roomMb)));
    }

    public static int comparator(int pendingMb) {
        return pendingMb <= 0 ? 0 : 1 + 14 * Math.min(pendingMb, HOLD_MB) / HOLD_MB;
    }
}
