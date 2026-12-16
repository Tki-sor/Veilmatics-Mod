package io.github.tki_sor.veilmatics.simulation;

/// A pair of open water towers on the same foundation. They have the same
/// cross section at any given elevation, though their top courses may differ.
/// Equal *levels* therefore mean equal mB, not equal percentages. No water
/// is stored in the fitting. An odd last mB stays put instead of oscillating.
public final class TankLink {
    public static final int MAX_SPAN = 8;
    public static final int MAX_DROP = 3;
    public static final int PERIOD = Electrical.TICKS_PER_SECOND / 2;
    public static final int STROKE = ProcessWater.BUCKET_MB / 2;
    public static final int SILL = TowerHead.BASE_MB / 2;

    private TankLink() {}

    public record Side(int volume, int capacity, int floor) {
        public Side {
            if (capacity < TowerHead.BASE_MB || capacity > TowerHead.MAX_MB || floor < 0
                    || floor > TowerHead.BASE_MB || volume < 0 || volume > capacity)
                throw new IllegalArgumentException("Invalid water tower");
        }
    }

    /// Positive: first to second. A side socket sits halfway up the base.
    /// A bottom socket can draw below that sill, never below the reserve.
    public static int stroke(Side first, Side second, boolean bottom) {
        if (first.volume < second.volume) return -stroke(second, first, bottom);
        int head = (first.volume - second.volume) / 2;
        int spare = first.volume - Math.max(first.floor, bottom ? 0 : SILL);
        return Math.max(0, Math.min(Math.min(STROKE, head), Math.min(spare, second.capacity - second.volume)));
    }
}
