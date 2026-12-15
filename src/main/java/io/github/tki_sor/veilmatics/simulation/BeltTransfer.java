package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.Electrical.TICKS_PER_SECOND;

import java.util.OptionalLong;

/// A dedicated conveyor fed from stocked storage into free storage. One
/// operation takes a part; the next hands it on. More segments delay the
/// first arrival but do not multiply the steady interval between parts.
public final class BeltTransfer {
    public static final int STANDARD_TICKS = 8;

    private BeltTransfer() {}

    public static int stepTicks(boolean fast) {
        return fast ? STANDARD_TICKS / 2 : STANDARD_TICKS;
    }

    public static int itemsPerMinute(boolean fast) {
        return 60 * TICKS_PER_SECOND / (2 * stepTicks(fast));
    }

    public static long lanes(double demandPerMinute, boolean fast) {
        if (!Double.isFinite(demandPerMinute) || demandPerMinute < 0)
            throw new IllegalArgumentException("Invalid storage throughput");
        double count = demandPerMinute / itemsPerMinute(fast);
        return (long) Math.ceil(count - 8 * Math.ulp(count));
    }

    /// Count the pickup tick as well as each segment across an initially empty lane.
    public static long firstTicks(int segments, boolean fast) {
        if (segments < 1) throw new IllegalArgumentException("Empty run");
        return (segments + 1L) * stepTicks(fast);
    }

    public static long delivered(long ticks, int segments, boolean fast) {
        long first = firstTicks(segments, fast);
        return ticks < first ? 0 : 1 + (ticks - first) / (2 * stepTicks(fast));
    }

    /// A wider bank changes the interval between loads but never the first arrival.
    public static OptionalLong lanesBy(long items, long deadlineTicks, int segments, boolean fast) {
        if (items < 0) throw new IllegalArgumentException("Negative cargo");
        long perLane = delivered(deadlineTicks, segments, fast);
        if (items == 0) return OptionalLong.of(0);
        return perLane == 0 ? OptionalLong.empty() : OptionalLong.of(Math.ceilDiv(items, perLane));
    }

    public static long finishTicks(long items, long lanes, int segments, boolean fast) {
        if (items < 0 || lanes < 0 || items > 0 && lanes == 0)
            throw new IllegalArgumentException("Invalid dispatch");
        if (items == 0) return 0;
        long afterFirst = Math.multiplyExact((items - 1) / lanes, 2L * stepTicks(fast));
        return Math.addExact(firstTicks(segments, fast), afterFirst);
    }
}
