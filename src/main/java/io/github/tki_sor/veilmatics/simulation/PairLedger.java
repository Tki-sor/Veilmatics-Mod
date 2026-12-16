package io.github.tki_sor.veilmatics.simulation;

/// The scales count incoming rising edges, not guessed units of water or items.
/// Each release spends one complete bill. A pulse received while braking (the
/// last object travelling down a belt, for example) belongs to the next bill.
public record PairLedger(int quotaA, int quotaB, long a, long b, long sets, long owed) {
    public static final int MAX = 64, BEAT = 2;
    public static final PairLedger EMPTY = new PairLedger(1, 1, 0, 0, 0, 0);
    // Leave headroom for exact integer products. In practice a mill clocking
    // at one edge per game tick would take more than a million years to fill.
    private static final long LIMIT = Long.MAX_VALUE / 128;

    public PairLedger {
        if (!legal(quotaA, quotaB, a, b, sets, owed))
            throw new IllegalArgumentException("Inconsistent pair balance");
    }

    private static boolean legal(int qa, int qb, long a, long b, long sets, long owed) {
        return qa >= 1 && qa <= MAX && qb >= 1 && qb <= MAX && a >= 0 && a <= LIMIT
                && b >= 0 && b <= LIMIT && (a < qa || b < qb) && sets >= 0 && sets <= LIMIT
                && owed >= 0 && owed <= sets;
    }

    public static PairLedger restore(int qa, int qb, long a, long b, long sets, long owed) {
        return legal(qa, qb, a, b, sets, owed) ? new PairLedger(qa, qb, a, b, sets, owed) : EMPTY;
    }

    public boolean full() { return Math.max(sets, Math.max(a, b)) == LIMIT; }
    public boolean clear() { return (a | b | owed) == 0; }
    public boolean brakeA() { return a >= quotaA || full(); }
    public boolean brakeB() { return b >= quotaB || full(); }
    public int creditA() { return (int) Math.min(a, quotaA); }
    public int creditB() { return (int) Math.min(b, quotaB); }

    /// 0–14 for combined fill; only a real discharge can show 15.
    public int progress() {
        return 7 * (creditA() * quotaB + creditB() * quotaA) / (quotaA * quotaB);
    }

    /// Positive: cyan has the weight. The beam bottoms out when a brake trips.
    public double tilt() {
        if (a >= quotaA) return 1;
        if (b >= quotaB) return -1;
        return (double) a / quotaA - (double) b / quotaB;
    }

    public PairLedger reset() {
        return new PairLedger(quotaA, quotaB, 0, 0, 0, 0);
    }

    public PairLedger set(boolean first, int value) {
        if (!clear() || value < 1 || value > MAX || value == (first ? quotaA : quotaB)) return this;
        return new PairLedger(first ? value : quotaA, first ? quotaB : value, 0, 0, 0, 0);
    }

    public PairLedger accept(boolean cyan, boolean copper) {
        if (full() || !cyan && !copper) return this;
        long left = a + (cyan ? 1 : 0);
        long right = b + (copper ? 1 : 0);
        if (left >= quotaA && right >= quotaB)
            return new PairLedger(quotaA, quotaB, left - quotaA, right - quotaB, sets + 1, owed + 1);
        return new PairLedger(quotaA, quotaB, left, right, sets, owed);
    }

    /// The pawl must always fall and dwell low between two complete sets.
    /// Pay one unit with strike() precisely when this returns 2 * BEAT.
    public int step(int phase) {
        return phase > 1 ? phase - 1 : owed > 0 ? 2 * BEAT : 0;
    }

    public PairLedger strike() {
        return owed == 0 ? this : new PairLedger(quotaA, quotaB, a, b, sets, owed - 1);
    }
}
