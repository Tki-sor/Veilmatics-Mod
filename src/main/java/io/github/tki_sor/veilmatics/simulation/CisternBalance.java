package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.ProcessWater.BUCKET_MB;

/// A broad bank adds endurance, not pressure. Only the vertical tower changes
/// the discharge interval. Every side chamber can be emptied in whole buckets.
public final class CisternBalance {
    public static final int LIMIT = 24, REACH = 8, CELL_MB = ProcessWater.RESERVE_MB;
    public static final int MAX_MB = TowerHead.MAX_MB + LIMIT * CELL_MB;
    public static final int INTERVAL = 5;

    private CisternBalance() {}

    public static int mark(int capacity, int floor) {
        return Math.min(capacity, Math.max(capacity - 4 * BUCKET_MB, floor + BUCKET_MB));
    }

    /// Positive deposits, negative replenishes. Ignore the final fractional
    /// bucket on either side, so a trickle cannot oscillate a whole bank.
    public static int exchange(int stored, int capacity, int floor) {
        int buckets = (stored - mark(capacity, floor)) / BUCKET_MB;
        return Math.clamp(buckets, -2, 2) * BUCKET_MB;
    }
}
