package io.github.tki_sor.veilmatics.research;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.math.BigInteger;

/// The final two specimens on two physical benches do not share their remaining charge.
/// An unpowered slide cannot donate its work to another bench.
public final class ResearchClock {
    public static final int UNKNOWN = -1;
    private ResearchClock() {}

    /// The analyzer settles a purchased sample on its next power-window tick.
    /// Ignore expired readings instead of claiming that an unseen bench finished.
    public static int settleTicks(int remainingJ, int watts, long elapsed) {
        if (remainingJ <= 0 || watts <= 0 || elapsed < 0 || elapsed >= PowerWindow.TICKS) return 0;
        long budget = (long) watts * PowerWindow.TICKS / Electrical.TICKS_PER_SECOND;
        if (budget == 0) return 0;
        long windows = (remainingJ + budget - 1) / budget;
        return Math.toIntExact(windows * PowerWindow.TICKS - elapsed);
    }

    static BigInteger secondScale(long watts) {
        return BigInteger.valueOf(watts).multiply(BigInteger.valueOf(Electrical.TICKS_PER_SECOND));
    }

    /// Work is priced in power × game ticks so half-seconds aren't independently
    /// rounded on every project. Unstarted samples still assume continued supply.
    static BigInteger duration(BigInteger waveJ, long watts, int lastSlideTicks, boolean allOnBenches) {
        var estimate = waveJ.multiply(BigInteger.valueOf(Electrical.TICKS_PER_SECOND));
        if (lastSlideTicks <= 0) return estimate;
        var last = BigInteger.valueOf(watts).multiply(BigInteger.valueOf(lastSlideTicks));
        return allOnBenches ? last : estimate.max(last);
    }
}
