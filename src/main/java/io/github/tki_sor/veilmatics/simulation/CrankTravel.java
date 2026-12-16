package io.github.tki_sor.veilmatics.simulation;

/// A pair of opposed admission ports and a 10-tooth eccentric.
/// One tooth lifts an item or strikes the lightened ram. A standard
/// ram takes two. No rounding loss between residual and fresh steam.
public final class CrankTravel {
    public static final int TOOTH_J = 200;
    public static final int TEETH = 10;
    public static final int GAUGE_J = Expansion.EXPANDED_J;
    public static final int MAX_J = GAUGE_J + TOOTH_J;
    private CrankTravel() {}

    public static int teeth(int reserveJ) {
        return Math.clamp(reserveJ / TOOTH_J, 0, MAX_J / TOOTH_J);
    }

    public static int signal(int reserveJ) {
        return Math.min(15, Math.ceilDiv(teeth(reserveJ) * 15, GAUGE_J / TOOTH_J));
    }

    public static int advance(int previous, int teeth, boolean simultaneous) {
        int position = ((previous & 15) + teeth) % TEETH;
        int travel = Math.min(TEETH, teeth + (simultaneous ? previous >>> 4 : 0));
        return position | travel << 4;
    }

    /// Move only for accepted work. The final crank angle survives a
    /// jam, a closed valve, a chunk reload and a disconnected shaft.
    public static float angle(int program, float ticks) {
        int travel = Math.clamp(program >>> 4, 0, TEETH);
        float t = Math.clamp(ticks / (travel == 1 ? 2f : 4f), 0f, 1f);
        float eased = t * t * (3f - 2f * t);
        return ((program & 15) - travel * (1f - eased)) * (360f / TEETH);
    }
}
