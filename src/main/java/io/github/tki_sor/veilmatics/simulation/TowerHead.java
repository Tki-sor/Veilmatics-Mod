package io.github.tki_sor.veilmatics.simulation;

/// Hydrostatic head above a 16 B cold sump. Geometry, the outlet timing
/// and the workshop view use the same four bounded 8 B courses. No water
/// value exists in an empty span, between risers or under a detached section.
public final class TowerHead {
    public static final int BASE_MB = ProcessWater.RESERVE_MB;
    public static final int COURSE_MB = BASE_MB / 2;
    public static final int COURSES = 4;
    public static final int MAX_MB = BASE_MB + COURSES * COURSE_MB;

    private TowerHead() {}

    public static int capacity(int courses) {
        return BASE_MB + COURSE_MB * Math.clamp(courses, 0, COURSES);
    }
    public static int wet(int total) {
        return Math.ceilDiv(Math.clamp(total, BASE_MB, MAX_MB) - BASE_MB, COURSE_MB);
    }
    /// Zero is the large base glass; one is the first segment above it.
    public static int slice(int total, int row) {
        if (row < 0 || row > COURSES) return 0;
        return row == 0 ? Math.clamp(total, 0, BASE_MB)
                : Math.clamp(total - capacity(row - 1), 0, COURSE_MB);
    }
    public static double surface(int total) {
        int row = wet(total);
        return row + ReserveGlass.surface(slice(total, row) * (row > 0 ? 2 : 1));
    }
    /// Each wet stage drives the relief piston one quarter faster. Wait for
    /// the next complete tick. Adding height cannot speed an empty column.
    public static int period(int total) {
        return Math.ceilDiv(ProcessWater.EMERGENCY_TICKS * 4, 4 + wet(total));
    }
    public static double rate(int total) {
        return (double) ProcessWater.EMERGENCY_MB * Electrical.TICKS_PER_SECOND / period(total);
    }
}
