package io.github.tki_sor.veilmatics.simulation;

/// One paid movement per ten server ticks. A step names its *destination*
/// column, so a saved step can be replayed without another charge. Descents
/// are gravity-assisted and the open tongs recoil on a spring after delivery.
public record OverheadTravel(Phase phase, int column, int span, int origin) {
    public enum Phase { HOME, PICK, OUT, LOWER, OPEN, BACK, PARK, RELEASE, SEEK, DESCEND, ABORT }
    public static final int MAX_SPAN = 12;
    public static final int PERIOD = 10;
    public static final int IDLE_TICKS = 20;
    public static final int FULL_J = 500;
    public static final int EMPTY_J = 100;
    public static final OverheadTravel HOME = new OverheadTravel(Phase.HOME, 0, 0);

    public OverheadTravel(Phase phase, int column, int span) {
        this(phase, column, span, 0);
    }

    public OverheadTravel {
        if (phase == null || span < 0 || span > MAX_SPAN || column < 0 || column > span
                || origin < 0 || origin > 0 && (origin >= span || !(phase == Phase.PICK || phase == Phase.OUT))
                || (phase == Phase.HOME) != (span == 0)) throw new IllegalArgumentException("crane extent");
        boolean valid = switch (phase) {
            case HOME, PARK, RELEASE -> column == 0;
            case PICK -> column == origin;
            case SEEK -> column > 0;
            case OUT -> column > origin;
            case BACK -> column < span;
            case LOWER, OPEN, DESCEND, ABORT -> column == span;
        };
        if (!valid) throw new IllegalArgumentException("crane stroke");
    }

    public static OverheadTravel pick(int span) {
        return new OverheadTravel(Phase.PICK, 0, span);
    }

    /// The approach span ends at the collection plate, not at the receiving
    /// bay. No cargo is taken or reserved until the open jaws arrive there.
    public static OverheadTravel approach(int source) {
        return new OverheadTravel(Phase.RELEASE, 0, source);
    }

    public OverheadTravel collect(int target) {
        if (phase != Phase.DESCEND) throw new IllegalStateException("not at collection plate");
        return new OverheadTravel(Phase.PICK, column, target, column);
    }

    /// A rejected collection returns with the jaws still open. It never
    /// clamps on an empty pallet or raises a receipt at this column.
    public OverheadTravel cancel() {
        if (phase != Phase.DESCEND) throw new IllegalStateException("not at collection plate");
        return new OverheadTravel(Phase.ABORT, column, span);
    }

    public boolean loaded() {
        return phase == Phase.PICK || phase == Phase.OUT || phase == Phase.LOWER;
    }

    public int nextCost() {
        return switch (phase) {
            case HOME, PICK, DESCEND -> FULL_J;
            case RELEASE -> EMPTY_J;
            case SEEK -> column == span ? 0 : EMPTY_J;
            case OUT -> column == span ? 0 : FULL_J;
            case BACK, OPEN, ABORT -> column == 0 ? 0 : EMPTY_J;
            case LOWER, PARK -> 0;
        };
    }

    public OverheadTravel advance() {
        return switch (phase) {
            case HOME, DESCEND -> throw new IllegalStateException("choose an actual route before pickup");
            case RELEASE, SEEK -> column == span ? new OverheadTravel(Phase.DESCEND, column, span)
                    : new OverheadTravel(Phase.SEEK, column + 1, span);
            case PICK, OUT -> column == span ? new OverheadTravel(Phase.LOWER, column, span)
                    : new OverheadTravel(Phase.OUT, column + 1, span, origin);
            case LOWER -> new OverheadTravel(Phase.OPEN, column, span);
            case OPEN, ABORT, BACK -> column == 0 ? new OverheadTravel(Phase.PARK, 0, span)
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
            case OUT, SEEK -> column - 1 + glide(t, column == origin + 1, column == span);
            case BACK -> column + 1 - glide(t, column == span - 1, column == 0);
            default -> column;
        };
    }

    private static float glide(float t, boolean start, boolean stop) {
        if (start && stop) return smooth(t);
        if (start) return t * t * (2 - t);
        return stop ? t * (1 + t - t * t) : t;
    }

    // A pickup is one paid stroke shared by the clamp and the winding drum.
    // Never lift before the grip has landed, or pull away from a full bin.
    private static final float CLAMP = .24F;

    public float grip(float progress) {
        float clamp = smooth(Math.clamp(progress / CLAMP, 0, 1));
        return switch (phase) {
            case PICK -> clamp;
            case OPEN -> 1 - clamp;
            default -> loaded() ? 1 : 0;
        };
    }

    public float lowered(float progress) {
        float t = Math.clamp(progress, 0, 1);
        return switch (phase) {
            case HOME -> 1;
            case PICK, OPEN -> 1 - smooth(Math.max(0, (t - CLAMP) / (1 - CLAMP)));
            case RELEASE, ABORT -> 1 - smooth(t);
            case LOWER, PARK, DESCEND -> smooth(t);
            case OUT, BACK, SEEK -> 0;
        };
    }

    private static float smooth(float t) {
        return t * t * (3 - 2 * t);
    }
}
