package io.github.tki_sor.veilmatics.research;

import java.math.BigInteger;

public final class ResearchClockTest {
    public static void main(String[] args) {
        // Two equally powered benches: their last 1 and 3 kJ cannot be pooled and finished in one second.
        long watts = 4000;
        int early = ResearchClock.settleTicks(1000, 2000, 0);
        int late = ResearchClock.settleTicks(3000, 2000, 0);
        eq(10, early); eq(30, late);
        eq(30 * watts, ResearchClock.duration(BigInteger.valueOf(4000), watts, Math.max(early, late), true));
        eq(3, ResearchClock.settleTicks(1000, 4000, 7));
        eq(23, ResearchClock.settleTicks(3000, 2000, 7));
        eq(11, ResearchClock.settleTicks(1001, 2000, 9)); // Last window still occupies the bench.
        eq(0, ResearchClock.settleTicks(1000, 0, 2));
        eq(0, ResearchClock.settleTicks(1000, 2000, -1));
        eq(0, ResearchClock.settleTicks(1000, 2000, 10));
        // A remaining future wave keeps its supply assumption, with occupied slides as a lower bound.
        eq(160000, ResearchClock.duration(BigInteger.valueOf(8000), watts, 30, false));
        eq(120000, ResearchClock.duration(BigInteger.valueOf(4000), watts, 30, false));
        eq(80000, ResearchClock.duration(BigInteger.valueOf(4000), watts, 0, false));
        var huge = BigInteger.TEN.pow(35);
        if (!ResearchClock.duration(huge, watts, 30, false).equals(huge.multiply(BigInteger.valueOf(20))))
            throw new AssertionError("Large bills must not iterate visits or truncate their total.");
        eq(80000, ResearchClock.secondScale(watts));
    }
    private static void eq(long want, Number got) {
        if (got.longValue() != want) throw new AssertionError("Expected " + want + ", got " + got);
    }
}
