package io.github.tki_sor.veilmatics.simulation;

/// Geometry and work for both opposed cars. Heights are in blocks above
/// the sender's *loading floor*. Rise is the signed difference between
/// the two cable eyes, not the floors; either winch may stand on risers.
public record RopeSpan(int run, int rise, int near, int far, boolean legacy) {
    public static final int PERIOD = 10;
    public static final int MAX_RUN = 32;
    public static final int MAX_RISE = 24;
    public static final int MAX_MAST = 4;
    public static final int BATCH = 16;
    public static final double EYE = 13.5 / 16;
    public static final double LEAD = .8;
    // Half-block to the boundary, then the cage corners (3px) and the
    // maximum paid sway (0.58px). Reserve 0.58px extra for the coupler.
    private static final double SWEEP = .76;
    public static final double DEPTH = .71;
    public static final double TOP = .09;
    public static final double DWELL = .4;

    public RopeSpan(int run, int rise) { this(run, rise, 0, 0); }
    public RopeSpan(int run, int rise, int near, int far) { this(run, rise, near, far, false); }

    public RopeSpan {
        if (!fits(run, rise) || !mast(near) || !mast(far) || legacy && (near != 0 || far != 0))
            throw new IllegalArgumentException("Cannot rig this span");
    }

    public static boolean mast(int count) { return count >= 0 && count <= MAX_MAST; }

    public static boolean fits(int run, int rise) {
        return run >= 2 && run <= MAX_RUN && rise >= -MAX_RISE && rise <= MAX_RISE
                && Math.abs(rise) <= run - 2;
    }

    public int baseRise() { return rise + near - far; }
    public RopeSpan reverse() { return new RopeSpan(run, -rise, far, near, legacy); }

    /// Both drums are locked to the same brake. A shorter tower parks at
    /// the eye while the other car finishes hoisting through its longer lift.
    public int liftSteps() { return Math.max(near, far); }

    /// Pair the two winches without constructing another span on each frame.
    public boolean reverses(RopeSpan other) {
        return other != null && other.run == run && other.rise == -rise
                && other.near == far && other.far == near && other.legacy == legacy;
    }

    public int strokes() {
        return 2 + (int) Math.ceil(Math.hypot(run, rise) * .5) + 2 * liftSteps();
    }

    /// Descending cargo offsets only the opposing climb. Hauling out of a
    /// raised terminal is separate work; the descent into a bay is braked.
    public int energyJ(int forward, int backward) {
        if (forward < 0 || backward < 0 || forward > 64 || backward > 64)
            throw new IllegalArgumentException("Invalid basket load");
        int hoists = 6 * (near * (1 + forward) + far * (1 + backward));
        return 240 + run * (18 + forward + backward) + 6 * Math.abs(rise)
                + 6 * Math.max(0, rise * (forward - backward)) + hoists;
    }

    /// Distribute individual joules instead of rounding a per-stroke average.
    public int nextCost(int totalJ, int completed) {
        int n = strokes();
        if (completed < 0 || completed >= n || totalJ < 0 || totalJ > 16384)
            throw new IllegalArgumentException("Invalid haul");
        return (completed + 1) * totalJ / n - completed * totalJ / n;
    }

    /// Short taut crossings should not demand a trench between the docks.
    /// Existing lines keep exactly the envelope with which they were rigged.
    public double sag() {
        if (legacy) return Math.min(run, 20) * .025;
        double longSpan = Math.max(0, run - 6) / 26.0;
        return (1 + 15 * longSpan * longSpan) / 32;
    }

    public double height(double distance) { return heightAt(parameter(distance)); }

    private double parameter(double distance) {
        return Math.clamp((distance - LEAD) / (run - 2 * LEAD), 0.0, 1.0);
    }

    private double heightAt(double u) {
        return EYE + near + u * (rise - 4 * sag() * (1 - u));
    }

    /// Exact low point, including a minimum strictly inside either face.
    /// The same sweep drives the clearance ribbon and the server check.
    public double underside(double distance) { return height(distance) - DEPTH; }

    public double lowest(int column) {
        double low = parameter(column - SWEEP);
        double high = parameter(column + SWEEP);
        double u = Math.clamp(.5 - rise / (8 * sag()), low, high);
        return heightAt(u) - DEPTH;
    }

    public int floor(int column) { return (int) Math.floor(lowest(column)); }

    public int ceiling(int column) {
        return (int) Math.floor(Math.max(height(column - SWEEP), height(column + SWEEP)) + TOP);
    }

    private static double smooth(double u) {
        double t = Math.clamp(u, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /// Ring and bottom sling descend together. No part of the basket crosses
    /// into the next cell until both have been raised to the cable.
    public double drop(double completed) {
        if (near > 0 && completed < near + DWELL)
            return near * smooth(1 - (completed - DWELL) / near);
        if (far > 0 && completed > strokes() - far - DWELL)
            return far * smooth(1 - (strokes() - completed - DWELL) / far);
        return 0;
    }

    public double distance(double completed) {
        double duration = strokes() - 2 * (DWELL + liftSteps());
        double t = Math.clamp(completed - DWELL - liftSteps(), 0, duration);
        // Ease into a constant running speed, and brake in mirror image.
        double ramp = Math.min(.85, duration / 3);
        double speed = run / (duration - ramp);
        if (t <= ramp) return speed * t * t / (2 * ramp);
        if (t >= duration - ramp) return run - speed * (duration - t) * (duration - t) / (2 * ramp);
        return speed * (t - ramp / 2);
    }

    /// Signed degrees around the grip, never a free-running idle animation.
    /// Position is a fraction of paid strokes, so blocked cars do not drift.
    public double rockDegrees(double completed) {
        double t = completed - DWELL - liftSteps();
        double d = strokes() - 2 * (DWELL + liftSteps());
        return swing(t, d) - swing(d - t, d);
    }

    private static double swing(double t, double duration) {
        double u = t / Math.min(duration * .5, 2.15);
        if (u <= 0 || u >= 1) return 0;
        return -2.85 * Math.sin(2 * Math.PI * u) * (1 - smooth(u));
    }
}
