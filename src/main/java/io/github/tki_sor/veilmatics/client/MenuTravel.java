package io.github.tki_sor.veilmatics.client;

/// A reversible, wall-clock progress strip. Travel time is proportional to the
/// unfinished distance; no deferred callbacks, animation thread or tick queue.
final class MenuTravel {
    static final long OPEN_NS = 144_000_000L;
    static final long CLOSE_NS = 96_000_000L;
    static final long PAGE_NS = 112_000_000L;
    private long epoch;
    private double from;
    private boolean entered;

    void aim(boolean open, long now, boolean instant) {
        from = instant ? (open ? 1 : 0) : linear(now);
        entered = open;
        epoch = now;
    }

    private double linear(long now) {
        long age = Math.max(0, now - epoch);
        return entered ? Math.min(1, from + (double) age / OPEN_NS)
                : Math.max(0, from - (double) age / CLOSE_NS);
    }

    float light(long now) {
        double f = linear(now);
        return (float) (f * f * (3 - 2 * f));
    }

    boolean leaving(long now) {
        return !entered && linear(now) > 0;
    }

    static int lift(float light) {
        return Math.round(4 * (1 - light));
    }

    static int ink(int argb, float light) {
        return Math.round((argb >>> 24) * light) << 24 | (argb & 0xffffff);
    }

    static int nudge(long elapsed, boolean reduced) {
        if (reduced || elapsed >= PAGE_NS) return 0;
        double remain = 1 - Math.max(0, elapsed) / (double) PAGE_NS;
        return (int) Math.round(3 * remain * remain);
    }
}
