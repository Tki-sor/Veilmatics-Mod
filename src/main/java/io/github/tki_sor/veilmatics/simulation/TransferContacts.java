package io.github.tki_sor.veilmatics.simulation;

/// The two shoes of a supply yoke share the same half-second as the copper
/// bus. Four kJ is the hard line limit, so two unsigned 16-bit lanes fit in
/// one word. The samples follow physical terminals even when priority flips.
public final class TransferContacts {
    private static final int TICKS = PowerWindow.TICKS;
    private final int[] paid = new int[TICKS];
    private long last = Long.MIN_VALUE;
    private int sum;
    private int complete;

    public void deliver(long now, boolean second, int amountJ) {
        if (amountJ <= 0) return;
        int slot = Math.floorMod(now, TICKS);
        if (now != last) {
            complete = read(now - 1);
            long gap = now - last;
            if (gap >= TICKS || gap < 0) {
                java.util.Arrays.fill(paid, 0);
                sum = 0;
            } else {
                for (int i = 0; i < gap; i++) {
                    int old = (slot + TICKS - i) % TICKS;
                    sum -= paid[old];
                    paid[old] = 0;
                }
            }
            last = now;
        }
        int both = second ? amountJ << 16 : amountJ;
        paid[slot] += both;
        sum += both;
    }

    /// Reading the meter neither starts nor extends an interval.
    public int read(long now) {
        long gap = now - last;
        if (gap >= TICKS || gap < 0) return 0;
        int held = sum;
        for (int i = 0, slot = Math.floorMod(now, TICKS); i < gap; i++)
            held -= paid[(slot + TICKS - i) % TICKS];
        return held;
    }

    /// At t+10 the previous payment may just have expired, but its successor
    /// might not run until later in the same tick. A comparator always reads
    /// through t-1, independent of the relative scheduling of the two blocks.
    public int settled(long now) {
        return mask(settledSample(now));
    }

    public int settledSample(long now) {
        return now == last ? complete : read(now - 1);
    }

    public static int watts(int sample, boolean second) {
        return (second ? sample >>> 16 : sample & 65535) * Electrical.TICKS_PER_SECOND / TICKS;
    }

    public static int mask(int sample) {
        return ((sample & 65535) == 0 ? 0 : 1) | (sample >>> 16 == 0 ? 0 : 2);
    }

    public static int signal(int mask, boolean secondFirst) {
        if (secondFirst && mask > 0 && mask < 3) mask = 3 - mask;
        return 5 * mask;
    }

    /// A contact closes under load, never just because a source is wired in.
    /// Travel is on the game clock, not one jump per rendered frame.
    public static final class Blade {
        private boolean closed;
        private float start;
        private double time = Double.NaN;

        public float sample(long now, float part, boolean active) {
            double t = now + (double) part;
            if (Double.isNaN(time) || t < time) {
                closed = active;
                time = t;
                start = active ? 1 : 0;
            }
            float fraction = (float) Math.min(1, (t - time) / (closed ? 2 : 4));
            float ease = fraction * fraction * (3 - 2 * fraction);
            float height = start + ((closed ? 1 : 0) - start) * ease;
            if (closed != active) {
                start = height;
                time = t;
                closed = active;
            }
            return height;
        }
    }
}
