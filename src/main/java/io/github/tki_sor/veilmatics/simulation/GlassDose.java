package io.github.tki_sor.veilmatics.simulation;

/// Encodes actual volume classes, never a guessed value for a neighbouring face.
/// These bins drive *art only*. The inspection meter accounts in exact mB.
/// The two-byte vanilla block event remains one event for every ordinary run;
/// only a split whose outlets have different doses needs another event.
public final class GlassDose {
    public static final int SIDES = 63;
    public static final int UNSPECIFIED = 6;
    private static final int[] FLOOR = {1, 32, 64, 125, 250, 500, 750, 1_000};
    private static final int[] HOLD = {16, 18, 20, 28, 48, 64, 74, 88};

    private GlassDose() {}

    public static int band(int amount) {
        if (amount >= 250) return amount >= 750 ? (amount >= 1_000 ? 7 : 6) : (amount >= 500 ? 5 : 4);
        return amount >= 64 ? (amount >= 125 ? 3 : 2) : (amount >= 32 ? 1 : 0);
    }

    /// The rooted dispatch tree visits each downstream face at most once.
    /// Store its three-bit grade beside the original six-bit face mask.
    public static int outlet(int face, int amount) {
        return 1 << face | band(amount) << (6 + 3 * face);
    }

    public static int grade(int packed, int face) { return packed >>> (6 + 3 * face) & 7; }

    public static int same(int packed, int band) {
        int matches = 0;
        for (int bits = packed & SIDES; bits != 0; bits &= bits-1) {
            int side = Integer.numberOfTrailingZeros(bits);
            if (grade(packed, side) == band) matches |= 1 << side;
        }
        return matches;
    }

    /// Return the next two event bytes (ports in low six bits, flow above).
    /// Source, when known, represents the true sum of downstream volumes; send
    /// it once. A fork may need a source-only group followed by smaller legs.
    /// The caller clears the returned ports from packed, then passes UNSPECIFIED.
    public static int group(int packed, int source, int depth, int total) {
        int band = source == UNSPECIFIED
                ? grade(packed, Integer.numberOfTrailingZeros(packed & SIDES)) : band(total);
        return same(packed, band) | flow(source, depth, band) << 6;
    }

    public static boolean valid(int ports, int flow) {
        int source = flow & 7;
        return source < UNSPECIFIED || source == UNSPECIFIED && (ports & SIDES) != 0;
    }

    public static int flow(int source, int depth, int band) {
        return source | Math.min(3, depth) << 3 | band << 5;
    }

    public static int delay(int flow, boolean reverse) {
        int step = flow >>> 3 & 3;
        return reverse ? 3 - step : step;
    }

    public static int hold(int band, boolean hot) { return hot ? 28 : HOLD[band]; }

    /// The first pulse allows for a slow pump. Once the same arm has a cadence,
    /// give the next stroke six ticks of slack before its eight-tick coast.
    static int hold(int band, boolean hot, int cadence) {
        int limit = hold(band, hot);
        return cadence == 0 ? limit : Math.min(limit, Math.max(24, cadence + 14));
    }

    /// Compare a conservative dose against the observed interval between real
    /// deliveries. A pair of half-buckets at 2 s cadence reads like 1 B at 4 s.
    static int speed(int band, int cadence) {
        if (cadence <= 0 || cadence > 100) return 1 + (band >> 1);
        int twenty = FLOOR[band] * 20;
        if (twenty <= 125 * cadence) return 1;
        if (twenty <= 250 * cadence) return 2;
        return twenty <= 500 * cadence ? 3 : 4;
    }
}
