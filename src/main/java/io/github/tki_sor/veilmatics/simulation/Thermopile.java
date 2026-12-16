package io.github.tki_sor.veilmatics.simulation;

/// A 1 B pot has the furnace value of 12½ coal. The well is metered in
/// millibuckets, not pots: the last fractional draw stays in the collector.
public final class Thermopile {
    public static final int RATED_W = 4_000;
    public static final int WATER_PER_LAVA = 4;
    public static final int J_PER_MB = Electrical.STEAM_BATCH_J / 80;
    public static final int FULL_J = ProcessWater.QUENCH_LAVA_MB * J_PER_MB;
    public static final int MAX_DELIVERY_J = RATED_W * PowerWindow.TICKS / Electrical.TICKS_PER_SECOND;

    private Thermopile() {}

    public static int available(int waterMb, int lavaMb, int storedJ) {
        return Math.clamp(Math.min(lavaMb, waterMb / WATER_PER_LAVA), 0, ProcessWater.QUENCH_LAVA_MB) * J_PER_MB
                + Math.clamp(storedJ, 0, J_PER_MB - 1);
    }

    public static int gauge(int waterMb, int lavaMb, int storedJ) {
        return Math.min(15, Math.ceilDiv(available(waterMb, lavaMb, storedJ) * 15, FULL_J));
    }

    public record Draw(int deliveredJ, int lavaMb, int reserveJ) {
        public int waterMb() { return lavaMb * WATER_PER_LAVA; }
    }

    /// Exact requests cannot silently dip into the next bus window.
    public static Draw draw(int waterMb, int lavaMb, int storedJ, int askedJ, boolean exact) {
        int saved = Math.clamp(storedJ, 0, J_PER_MB - 1);
        int paid = Math.min(Math.min(MAX_DELIVERY_J, askedJ), available(waterMb, lavaMb, saved));
        if (paid <= 0 || exact && paid != askedJ) return new Draw(0, 0, saved);
        int hot = Math.ceilDiv(Math.max(0, paid - saved), J_PER_MB);
        return new Draw(paid, hot, saved + hot * J_PER_MB - paid);
    }
}
