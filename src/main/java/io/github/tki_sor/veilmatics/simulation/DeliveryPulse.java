package io.github.tki_sor.veilmatics.simulation;

/// A short, on-demand strip chart. Each nibble is one *complete* half-second,
/// oldest at the low end. The open interval never changes the last reported rate.
public final class DeliveryPulse {
    public static final int SPAN = 10;
    public static final int WIDTH = 8;
    public static final int LEASE = 3 * SPAN;

    private long lastPoll;
    private long boundary;
    private long lastDelivery;
    private int inFlight;
    private int samples;
    private int spans;

    public DeliveryPulse(long now) {
        start(now);
    }

    private void start(long now) {
        lastPoll = boundary = now;
        lastDelivery = Long.MIN_VALUE;
        inFlight = samples = spans = 0;
    }

    public void observe(long now) {
        if (!live(now)) start(now);
        else {
            advance(now);
            lastPoll = now;
        }
    }

    /// Called only after the next station accepted the item. A blocked or
    /// unloaded receiver contributes zero; retries do not inflate throughput.
    public boolean delivered(long now) {
        if (!live(now)) return false;
        advance(now);
        if (now != lastDelivery) {
            ++inFlight;
            lastDelivery = now;
        }
        return true;
    }

    private boolean live(long now) {
        return now >= lastPoll && now >= lastDelivery && now - lastPoll <= LEASE;
    }

    private void advance(long now) {
        int elapsed = (int)((now - boundary) / SPAN);
        if (elapsed == 0) return;
        // A live lease spans at most three intervals. Zero-filled slots record idle time.
        samples = samples >>> (elapsed * 4) | inFlight << ((WIDTH - elapsed) * 4);
        inFlight = 0;
        boundary += (long)elapsed * SPAN;
        spans = Math.min(WIDTH, spans + elapsed);
    }

    public int samples() { return samples; }
    public int spans() { return spans; }

    public static int total(int samples) {
        int sum = 0;
        for (int i = 0; i < WIDTH; ++i) {
            sum += samples & 15;
            samples >>>= 4;
        }
        return sum;
    }
}
