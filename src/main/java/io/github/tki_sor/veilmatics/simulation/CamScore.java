package io.github.tki_sor.veilmatics.simulation;

/// Two banks of physical cams. Dog positions beyond the loop stop are parked, not erased.
/// The whole score fits into twenty bits, so changing it needs just one menu transaction.
public record CamScore(int word) {
    public static final int STEPS = 8, LEFT = 1, RIGHT = 2;
    public static final int STRIKE_TICKS = 2;
    public static final int MASK = (1 << 20) - 1;
    private static final int LENGTH = 7 << 16, PULSE = 1 << 19;
    public static final CamScore SHUTTLE = new CamScore(0x7aa55);

    public CamScore {
        if ((word & ~MASK) != 0) throw new IllegalArgumentException("score exceeds two tracks");
    }

    public int span() { return 1 + ((word & LENGTH) >>> 16); }
    public boolean pulsed() { return (word & PULSE) != 0; }
    public int advance(int step) { return step >= span() - 1 ? 0 : step + 1; }

    public int contacts(int step) {
        if (step < 0 || step >= STEPS) return 0;
        return ((word >>> step) & 1) | ((word >>> (step + 7)) & 2);
    }

    public boolean ringing(int step, long age) {
        return pulsed() && step >= 0 && age >= 0 && age < STRIKE_TICKS;
    }

    public int drive(int step, long age) {
        return !pulsed() || ringing(step, age) ? contacts(step) : 0;
    }

    public CamScore length(int steps) {
        return new CamScore((word & ~LENGTH) | ((Math.clamp(steps, 1, STEPS) - 1) << 16));
    }

    public CamScore togglePulse() { return new CamScore(word ^ PULSE); }

    public CamScore peg(int row, int step, boolean raised) {
        if ((row != LEFT && row != RIGHT) || step < 0 || step >= STEPS) return this;
        int bit = 1 << (row == LEFT ? step : step + 8);
        return new CamScore(raised ? word | bit : word & ~bit);
    }

    /// Nudge one bank along the arbor, wrapping inside the active span only.
    public CamScore shift(int row, boolean forward) {
        if (row != LEFT && row != RIGHT) return this;
        int offset = row == LEFT ? 0 : 8;
        int n = span(), mask = (1 << n) - 1;
        int pins = (word >>> offset) & mask;
        int shifted = forward ? (pins << 1) | (pins >>> (n - 1)) : (pins >>> 1) | (pins << (n - 1));
        return new CamScore((word & ~(mask << offset)) | ((shifted & mask) << offset));
    }

    /// A quick way to derive an alternating selector: held positions are mutually exclusive.
    public CamScore complement() {
        int active = (1 << span()) - 1;
        return new CamScore((word & ~(active << 8)) | ((~word & active) << 8));
    }

    public CamScore clear() { return new CamScore(word & ~0xffff); }
}
