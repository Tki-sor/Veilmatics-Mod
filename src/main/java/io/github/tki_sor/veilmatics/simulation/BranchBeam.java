package io.github.tki_sor.veilmatics.simulation;

/// A two-pan mechanical distributor. It accounts at the outlet, not on
/// command. A wet branch earns turns for the other, including the overrun
/// of the final pump stroke. No flow is generated or reserved by the beam.
public final class BranchBeam {
    public enum Ratio {
        EVEN(1,1), LEFT(2,1), RIGHT(1,2), TRIPLE_LEFT(3,1), TRIPLE_RIGHT(1,3), THREE_TWO(3,2), TWO_THREE(2,3);
        public final int a, b;
        Ratio(int a, int b) { this.a = a; this.b = b; }
        public int band() { return a * b * QUANTUM; }
        public Ratio next() { return ALL[(ordinal()+1) % ALL.length]; }
        private static final Ratio[] ALL = values();
        public static Ratio read(int code) { return code >= 0 && code < ALL.length ? ALL[code] : EVEN; }
    }
    public static final int QUANTUM = 250;
    public static final int GRACE = Electrical.TICKS_PER_SECOND * 2;
    public static final int REST = Electrical.TICKS_PER_SECOND * 4;
    public static final long LIMIT = 1_000_000_000_000L;
    private static final int TRAVEL = 4;

    private int balance;
    private boolean requested;
    private long a, b, watch, rest;

    public void clear() {
        a = b = watch = rest = balance = 0;
        requested = false;
    }

    /// No guessed wall time when a valve loads again. If a try was in
    /// flight, it will receive a fresh grace interval after reattachment.
    public void restore(Ratio ratio, long sumA, long sumB, int offset, boolean second) {
        clear();
        a = Math.clamp(sumA, 0L, LIMIT);
        b = Math.clamp(sumB, 0L, LIMIT);
        int limit = TRAVEL * ratio.band();
        balance = Math.clamp(offset, -limit, limit);
        requested = second;
    }

    public void prime(Ratio ratio, long now, boolean second) {
        requested = second;
        balance = second ? ratio.band() : 0;
        watch = now + GRACE;
        rest = 0;
    }

    public void arm(long now) {
        watch = now + GRACE;
        rest = 0;
    }

    public long a() { return a; }
    public long b() { return b; }
    public int balance() { return balance; }
    public boolean second() { return requested; }
    public boolean checking() { return watch != 0; }
    public boolean rest() { return rest != 0; }
    public boolean pending() { return checking() || rest(); }

    /// Off is distinct from all-B. The remaining 15 notches encode the
    /// actual A fraction, not the requested ratio or the valve position.
    public int indication() {
        long total = a + b;
        return total == 0 ? 0 : 1 + (int)((14*a + total/2) / total);
    }

    /// All receipts observed in the same game step are settled together.
    /// A 250 mB comparison weight is a scale setting, not a transfer limit.
    public void settle(long now, Ratio ratio, boolean pilot, long left, long right) {
        left = Math.clamp(left,0L,LIMIT);
        right = Math.clamp(right,0L,LIMIT);
        boolean arrived = left > 0 || right > 0;
        if (arrived) {
            a = Math.min(LIMIT, a + left);
            b = Math.min(LIMIT, b + right);
            int limit = TRAVEL * ratio.band();
            balance = Math.clamp(balance + left * ratio.b - right * ratio.a, -limit, limit);
        }
        if (!pilot) {
            watch = rest = 0;
        } else {
            if (rest != 0) {
                if (now < rest) return;
                rest = 0;
            }
            if (watch != 0) {
                if ((requested ? right : left) > 0) watch = 0;
                else if (now >= watch) {
                    // A sent stroke that never arrived is not a receipt.
                    // Return to the known branch once. Do not oscillate
                    // when both sides are idle, even with a loaded pipe.
                    requested = !requested;
                    rest = now + REST;
                    watch = 0;
                    return;
                } else return;
            }
        }
        if (!arrived) return;
        boolean next = requested ? balance > 0 : balance >= ratio.band();
        if (next != requested) {
            requested = next;
            if (pilot) watch = now + GRACE;
        }
    }
}
