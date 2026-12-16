package io.github.tki_sor.veilmatics.simulation;

/// A main rope and return rope with identical sag. End shoes leave enough
/// horizontal lead for the box to pass through the station before climbing.
public record RopeSpan(int run, int rise) {
    public static final int PERIOD = 10;
    public static final int MAX_RUN = 32;
    public static final int MAX_RISE = 24;
    public static final int BATCH = 16;
    public static final double EYE = 13.5 / 16;
    public static final double LEAD = .8;
    private static final double SWEEP = .76;

    public RopeSpan {
        if (!fits(run, rise)) throw new IllegalArgumentException("Cannot rig this span");
    }

    public static boolean fits(int run, int rise) {
        return run >= 2 && run <= MAX_RUN && rise >= -MAX_RISE && rise <= MAX_RISE
                && Math.abs(rise) <= run - 2;
    }

    public RopeSpan reverse() { return new RopeSpan(run, -rise); }

    public int strokes() {
        return 2 + (int) Math.ceil(Math.hypot(run, rise) * .5);
    }

    /// Rolling losses are paid both ways. There is no generation: a descending
    /// load offsets only the opposing climb and can never pay the traction bill.
    public int energyJ(int forward, int backward) {
        if (forward < 0 || backward < 0 || forward > 64 || backward > 64)
            throw new IllegalArgumentException("Invalid basket load");
        return 240 + run * (18 + forward + backward) + 6 * Math.abs(rise)
                + 6 * Math.max(0, rise * (forward - backward));
    }

    /// Distribute individual joules instead of rounding a per-stroke average.
    public int nextCost(int totalJ, int completed) {
        int n = strokes();
        if (completed < 0 || completed >= n || totalJ < 0 || totalJ > 16384)
            throw new IllegalArgumentException("Invalid haul");
        return (completed + 1) * totalJ / n - completed * totalJ / n;
    }

    public double sag() { return Math.min(run, 20) * .025; }

    public double height(double distance) {
        return heightAt(parameter(distance));
    }

    private double parameter(double distance) {
        return Math.clamp((distance - LEAD) / (run - 2 * LEAD), 0.0, 1.0);
    }

    private double heightAt(double u) {
        return EYE + u * (rise - 4 * sag() * (1 - u));
    }

    /// Bounds include half of the cabin's width as it crosses a block seam.
    /// Sag is convex; its minimum can be strictly between two block faces.
    public int floor(int column) {
        double low = parameter(column - SWEEP);
        double high = parameter(column + SWEEP);
        double u = Math.clamp(.5 - rise / (8 * sag()), low, high);
        return (int) Math.floor(heightAt(u) - .71);
    }

    public int ceiling(int column) {
        return (int) Math.floor(Math.max(height(column - SWEEP), height(column + SWEEP)) + .09);
    }

    public double distance(double completed) {
        // The initial and final 0.4 strokes belong to the grip mechanism.
        return run * Math.clamp((completed - .4) / (strokes() - .8), 0.0, 1.0);
    }
}
