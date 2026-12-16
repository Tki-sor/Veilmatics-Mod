package io.github.tki_sor.veilmatics.simulation;

/// One pawl on a five-profile drum. A tooth means a completed, accepted
/// hand-off. Jammed attempts, straight bypasses and simulations never wind it.
public final class SpurRatchet {
    public static final int THROUGH = 3;
    public static final int PAIRS = 4;

    private SpurRatchet() {}

    public static int limit(int cam) {
        return switch (cam) {
            case 0, 1, 2 -> 1 << cam;
            case PAIRS -> 3;
            default -> 0;
        };
    }

    public static boolean sideDue(int cam, int tooth) {
        return cam == PAIRS ? tooth >= 2 : cam != THROUGH && tooth >= limit(cam);
    }

    /// Twin dies each need two plates. In pairs mode the second piece must
    /// follow the first, and alternate pairs go to opposite dies. Backpressure
    /// therefore stops the input until the chosen lane will accept its piece.
    public static boolean permitsOverflow(int cam) {
        return cam != PAIRS;
    }

    public static int after(int cam, int tooth, boolean side) {
        if (cam == PAIRS) return (tooth + 1) & 3;
        return side ? 0 : Math.min(limit(cam), tooth + 1);
    }
}
