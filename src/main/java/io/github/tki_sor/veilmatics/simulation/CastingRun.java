package io.github.tki_sor.veilmatics.simulation;

/// A chill roll shares one pour with the core, not a second simulated inventory.
/// A full four-mold line fits one copper circuit even from cold stock.
public record CastingRun(int metal, int quantity, int hot, int carbon) {
    public static final int IRON = 1, COPPER = 2, STEEL = 3;
    public static final int LANES = 4, INTAKE = 16, CARBON = 4, COOLING = 100;

    public CastingRun {
        if (metal < IRON || metal > STEEL || quantity < 1 || quantity > LANES
                || hot < 0 || hot > quantity || carbon < 0 || carbon >= CARBON)
            throw new IllegalArgumentException("Invalid continuous casting charge");
    }

    public int fuel() { return metal == STEEL && quantity > carbon ? 1 : 0; }
    public int ticks() { return metal == STEEL ? 60 : 40; }
    public int water() { return quantity * (metal == STEEL ? 250 : 125); }
    public int watts() { return 2_000 * quantity - 1_000 * hot; }
    public int joules() { return watts() * ticks() / 20; }
    public int perMinute() { return 1200 * quantity / ticks(); }

    /// The launder holds heat, not free metal. One share cools every five
    /// seconds even while the chunk is asleep. Bits 0–1 are paid carbon;
    /// 2–4 latch the current pour width; 5+ hold its cool-down deadline.
    public static int fuelLeft(long state) { return (int) (state & 3); }
    public static int latched(long state) { return Math.min(LANES, (int) (state >>> 2 & 7)); }
    public static long latch(long state, int width) {
        return state & ~28L | (long) Math.clamp(width, 0, LANES) << 2;
    }
    private static long remaining(long state, long tick) {
        return Math.clamp((state >>> 5) - tick, 0L, (long) INTAKE * COOLING);
    }
    public static int warm(long state, long tick) {
        return (int) Math.ceilDiv(remaining(state, tick), COOLING);
    }
    private static long pack(long tick, long left, int flags) {
        return (left <= 0 ? 0L : (tick + Math.min(left, (long) INTAKE * COOLING)) << 5) | flags;
    }
    public static long receive(long state, long tick, int count) {
        return pack(tick, remaining(state, tick) + (long) Math.clamp(count, 0, INTAKE) * COOLING, (int) (state & 31));
    }
    public long settle(long state, long tick) {
        int residue = metal == STEEL ? carbon + fuel() * CARBON - quantity : carbon;
        return pack(tick, remaining(state, tick) - (long) hot * COOLING, residue);
    }

    /// One short render sample, including the previous progress for interpolation.
    public int program(int rack, int startJ, boolean poured, int left) {
        return metal | (poured ? 4 : 0) | quantity << 3 | hot << 6 | left << 9
                | rack << 11 | Math.clamp((long) startJ * 100 / joules(), 0, 100) << 23;
    }
    public static int idle(int rack, boolean steel, int left) {
        return rack << 11 | left << 9 | (steel ? STEEL : 0);
    }
    public static int material(int code) { return code & 3; }
    public static boolean poured(int code) { return (code & 4) != 0; }
    public static int count(int code) { return Math.min(LANES, code >>> 3 & 7); }
    public static int warmCount(int code) { return Math.min(count(code), code >>> 6 & 7); }
    public static int paidCarbon(int code) { return code >>> 9 & 3; }
    public static int rack(int code) { return code >>> 11 & 0xfff; }
    public static int start(int code) { return Math.min(100, code >>> 23 & 127); }
}
