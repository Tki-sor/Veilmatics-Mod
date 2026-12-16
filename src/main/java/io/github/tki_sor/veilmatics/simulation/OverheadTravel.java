package io.github.tki_sor.veilmatics.simulation;

/// One paid movement per ten server ticks. A step names its *destination*
/// column, so a saved step can be replayed without another charge. Descents
/// are gravity-assisted and the open tongs recoil on a spring after delivery.
public record OverheadTravel(Phase phase, int column, int span) {
    public enum Phase { HOME, PICK, OUT, LOWER, OPEN, BACK, PARK }
    public static final int MAX_SPAN = 12;
    public static final int PERIOD = 10;
    public static final int IDLE_TICKS = 20;
    public static final int FULL_J = 500;
    public static final int EMPTY_J = 100;
    public static final OverheadTravel HOME = new OverheadTravel(Phase.HOME, 0, 0);

    public OverheadTravel {
        if (phase == null || span < 0 || span > MAX_SPAN || column < 0 || column > span
                || (phase == Phase.HOME) != (span == 0)) throw new IllegalArgumentException("crane extent");
        boolean valid = switch (phase) {
            case HOME, PICK, PARK -> column == 0;
            case OUT -> column > 0;
            case BACK -> column < span;
            case LOWER, OPEN -> column == span;
        };
        if (!valid) throw new IllegalArgumentException("crane stroke");
    }

    public static OverheadTravel pick(int span) {
        return new OverheadTravel(Phase.PICK, 0, span);
    }

    public boolean loaded() {
        return phase == Phase.PICK || phase == Phase.OUT || phase == Phase.LOWER;
    }

    public int nextCost() {
        return switch (phase) {
            case HOME, PICK -> FULL_J;
            case OUT -> column == span ? 0 : FULL_J;
            case BACK, OPEN -> column == 0 ? 0 : EMPTY_J;
            case LOWER, PARK -> 0;
        };
    }

    public OverheadTravel advance() {
        return switch (phase) {
            case HOME -> throw new IllegalStateException("choose an actual route before pickup");
            case PICK, OUT -> column == span ? new OverheadTravel(Phase.LOWER, column, span)
                    : new OverheadTravel(Phase.OUT, column + 1, span);
            case LOWER -> new OverheadTravel(Phase.OPEN, column, span);
            case OPEN, BACK -> column == 0 ? new OverheadTravel(Phase.PARK, 0, span)
                    : new OverheadTravel(Phase.BACK, column - 1, span);
            case PARK -> HOME;
        };
    }

    public int signal() {
        if (phase == Phase.HOME || phase == Phase.PARK) return 0;
        return 1 + 14 * column / span;
    }

    /// Cubic starts and stops are only at physical end stops. In the middle
    /// of a straight rail the trolley must not jerk once per block.
    public float reach(float progress) {
        float t = Math.clamp(progress, 0, 1);
        return switch (phase) {
            case OUT -> column - 1 + glide(t, column == 1, column == span);
            case BACK -> column + 1 - glide(t, column == span - 1, column == 0);
            default -> column;
        };
    }

    private static float glide(float t, boolean start, boolean stop) {
        if (start && stop) return smooth(t);
        if (start) return t * t * (2 - t);
        return stop ? t * (1 + t - t * t) : t;
    }

    public float lowered(float progress) {
        float t = smooth(Math.clamp(progress, 0, 1));
        return switch (phase) {
            case HOME -> 1;
            case PICK, OPEN -> 1 - t;
            case LOWER, PARK -> t;
            case OUT, BACK -> 0;
        };
    }

    private static float smooth(float t) {
        return t * t * (3 - 2 * t);
    }
}
