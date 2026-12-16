package io.github.tki_sor.veilmatics.simulation;

/// Thermal image of a branch, in joules. One full cable burst is ordinary
/// inrush. Above that, the coloured sections of the spring become visible.
/// The integral survives a dial change: only the cooling slope changes.
public final class ThermalStrip {
    public static final int IN_RUSH = PowerWindow.LINE_J;
    public static final int OPEN_J = 3 * IN_RUSH;
    public static final int LAST = 3;
    public static final int BANDS = 4;

    private ThermalStrip() {}

    public static int limitW(int notch) {
        return switch (notch) {
            case 0 -> 1_000;
            case 1 -> 2_000;
            case 2 -> 4_000;
            case 3 -> 6_000;
            default -> throw new IllegalArgumentException("breaker setting");
        };
    }

    /// A fixed number of integer joules cools every tick. Clamp elapsed time
    /// before multiplying so old, unloaded branches cost a single subtraction.
    public static int heat(int heldJ, long measuredAt, long now, int notch) {
        if (heldJ <= 0) return 0;
        int decay = limitW(notch) / Electrical.TICKS_PER_SECOND;
        int elapsed = Math.clamp(now - measuredAt, 0, OPEN_J / decay + 1);
        return Math.max(0, Math.min(heldJ, OPEN_J) - elapsed * decay);
    }

    public static int paid(int cooledJ, int acceptedJ) {
        return Math.clamp((long) cooledJ + Math.max(0, acceptedJ), 0, OPEN_J);
    }

    public static int bands(int heldJ) {
        if (heldJ <= IN_RUSH) return 0;
        return Math.min(BANDS, 1 + (heldJ - IN_RUSH - 1) / ((OPEN_J - IN_RUSH) / BANDS));
    }

    public static int untilReset(int heldJ, int notch) {
        return Math.ceilDiv(Math.max(0, heldJ - IN_RUSH), limitW(notch) / Electrical.TICKS_PER_SECOND);
    }

    public static boolean latched(int heldJ, boolean open, boolean automatic, boolean reset) {
        return heldJ >= OPEN_J || open && (heldJ > IN_RUSH || !automatic && !reset);
    }
}
