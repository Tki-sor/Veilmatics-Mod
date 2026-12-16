package io.github.tki_sor.veilmatics.simulation;

/// A keyed pair of public instrument readings. Compare the exact input
/// integers before the split-flap display rounds thousands. A released
/// feed or a change of scale cannot carry a previous relay hold across.
public record Deviation(int notch, Side side, int page) {
    // The low end fits single pieces. Higher notches also fit doses,
    // millibuckets, real watts, reservoir levels and wet-tower joules.
    private static final int[] LIMITS = {1, 2, 3, 4, 5, 8, 10, 12, 16, 20, 25, 32, 50, 64,
            100, 125, 200, 250, 500, 750, 1000, 1500, 2000, 4000, 8000, 16000, 32000, 64000};
    public enum Side { EITHER, CYAN, COPPER }
    public enum Condition { LOST, LOST_A, LOST_B, SCALE, BALANCED, AHEAD_A, AHEAD_B }
    public static final Deviation DEFAULT = new Deviation(0, Side.EITHER, 0);
    public static final int STEPS = 60;

    public Deviation {
        notch = Math.clamp(notch, 0, LIMITS.length - 1);
        page = Math.clamp(page, 0, 3);
        if (side == null) side = Side.EITHER;
    }

    public Deviation adjust(int amount) { return new Deviation(notch + amount, side, page); }
    public Deviation turn() { return new Deviation(notch, Side.values()[(side.ordinal() + 1) % 3], page); }
    public Deviation next() { return new Deviation(notch, side, page + 1 & 3); }
    public int limit() { return LIMITS[notch]; }
    public int release() { return limit() / 2; }
    public int packed() { return notch | side.ordinal() << 5 | page << 7; }
    public static Deviation read(int packed) {
        if (packed < 0 || packed > 511 || (packed & 31) >= LIMITS.length || (packed >>> 5 & 3) >= 3)
            return DEFAULT;
        return new Deviation(packed & 31, Side.values()[packed >>> 5 & 3], packed >>> 7);
    }

    /// stamp is the signed instrument identity, not an amount. A negative
    /// stamp means copper was leading when the trip was thrown.
    public record Result(Condition condition, int stamp, int steps, long difference) {
        public boolean high() { return stamp != 0; }
        public boolean broken() { return condition.ordinal() < Condition.BALANCED.ordinal(); }
        public int signal() { return broken() ? 2 : high() ? 1 : 0; }
        public int comparator() { return Math.ceilDiv(15 * Math.abs(steps), STEPS); }
    }

    public Result compare(int typeA, long a, int typeB, long b, int previous) {
        boolean first = typeA > 0 && a >= 0;
        boolean second = typeB > 0 && b >= 0;
        if (!first || !second) return new Result(first ? Condition.LOST_B : second ? Condition.LOST_A
                : Condition.LOST, 0, 0, 0);
        if (typeA != typeB) return new Result(Condition.SCALE, 0, 0, 0);
        // Both operands are nonnegative, so subtraction is safe even at
        // a lifetime tally of Long.MAX_VALUE. Cap only the physical sweep.
        long delta = a - b;
        long gap = Math.abs(delta);
        int sign = Long.signum(delta);
        boolean enabled = sign > 0 ? side != Side.COPPER : sign < 0 && side != Side.CYAN;
        int stamp = sign * typeA;
        boolean on = enabled && (gap >= limit() || stamp == previous && gap > release());
        int steps = (int) Math.ceilDiv(Math.min(gap, limit()) * STEPS, limit());
        return new Result(sign > 0 ? Condition.AHEAD_A : sign < 0 ? Condition.AHEAD_B : Condition.BALANCED,
                on ? stamp : 0, sign * steps, gap);
    }
}
