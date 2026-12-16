package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.ProcessWater.RESERVE_MB;

/// A sight-line bench, not a recipe that spends a bucket. A separate
/// pressure source sweeps the line, then the tank sets its static surface.
/// The height and clipping planes are the same as the installed glass.
public final class SaddleTrial {
    public static final int TICKS = 4 * Electrical.TICKS_PER_SECOND;
    public static final int START_MB = 11_500;
    public static final int PLAIN_MB = lip(false), ARCH_MB = lip(true);

    private SaddleTrial() {}

    private static int lip(boolean arch) {
        int dry = 0, wet = RESERVE_MB;
        while (wet - dry > 1) {
            int test = (wet + dry) >>> 1;
            if (ReserveGlass.clears(head(test), arch)) wet = test;
            else dry = test;
        }
        return wet;
    }

    private static float head(int water) {
        return (float) (ReserveGlass.surface(water) - .5);
    }

    public enum View {
        WATER_OVER, WATER_UNDER, SHARED;
        public boolean arch() { return this == WATER_OVER; }
        public int firstWet() { return arch() ? ARCH_MB : PLAIN_MB; }

        public Column settle(int volume) {
            if (volume < 0 || volume > RESERVE_MB) throw new IllegalArgumentException("Tank outside sight glass");
            float height = head(volume);
            boolean through = ReserveGlass.clears(height, arch());
            boolean inlet = through || ReserveGlass.clears(height, false);
            return new Column(volume, height, inlet, through);
        }

        public Stroke pulse(double phase, boolean pressed) {
            if (!pressed) return Stroke.NONE;
            // Fixed displacement, deliberately independent of network speed.
            double t = Math.clamp((phase - .10) / .77, 0.0, 1.0);
            double front = Math.min(1, 1.7 * t), tail = Math.max(0, 1.7 * t - .7);
            if (tail >= front) return Stroke.NONE;
            boolean port = tail <= .5 && front >= .5;
            return new Stroke(tail, front, port && this != SHARED, port && this == SHARED);
        }
    }

    /// Height is in blocks above the centre line, not buckets in the pipe.
    public record Column(int volume, float height, boolean inlet, boolean through) {}

    public record Stroke(double tail, double front, boolean hot, boolean refused) {
        private static final Stroke NONE = new Stroke(0, 0, false, false);
        public boolean flowing() { return tail < front; }
    }
}
