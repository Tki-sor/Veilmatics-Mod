package io.github.tki_sor.veilmatics.simulation;

/// A repeated instrument stroke. Time smooths a confirmed reading only; an
/// idle sample cannot advance the dial, even if the previous one was active.
public final class StrokeDial {
    private final int full;
    private final double travel;
    private boolean set;
    private int target;
    private double at, start;

    public StrokeDial(int full, double travelTicks) {
        if (full <= 0 || !(travelTicks > 0)) throw new IllegalArgumentException("Invalid dial");
        this.full = full;
        this.travel = travelTicks;
    }

    public float sample(int paid, boolean running, double tick) {
        int value = Math.clamp(paid, 0, full);
        if (!set || !running || tick < at) {
            set = true;
            start = target = value;
            at = tick;
        } else if (value != target) {
            // Take no shortcuts across zero when the next batch begins.
            start = read(tick);
            if (value < target) start -= full;
            target = value;
            at = tick;
        }
        double here = read(tick);
        if (here < 0) here += full;
        return (float)Math.clamp(here / full, 0, 1);
    }

    private double read(double tick) {
        return start + (target - start) * Math.clamp((tick - at) / travel, 0, 1);
    }

    /// The glass uses bucket detents. A captured pointer can overshoot
    /// either end without an invalid button index reaching the server.
    public static int setting(double y, int top, int bottom) {
        if (top >= bottom) throw new IllegalArgumentException("Reversed gauge");
        double position = Math.clamp((bottom - y) / (bottom - top), 0, 1);
        return (int)Math.round(position * ReserveValve.STEPS);
    }
}
