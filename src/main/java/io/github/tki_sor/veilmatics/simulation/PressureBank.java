package io.github.tki_sor.veilmatics.simulation;

/// A drum accepts whole, paid admissions. A batch fired before an
/// expansion machine was fitted still gives only 4 kJ per stroke.
/// The oldest grade is the low bit; empty slots never retain that grade.
public record PressureBank(int strokes, int grades, long previous, long latest, int wetMask) {
    // Old drums retain all their work, but no water can be claimed without
    // evidence it came from a paid, non-recirculating boiler admission.
    public PressureBank(int strokes, int grades, long previous, long latest) {
        this(strokes, grades, previous, latest, 0);
    }
    public static final int SLOTS = Expansion.ADMISSIONS;
    public static final int RECOVERY_TICKS = 10;
    public static final int DRAIN = 0, FINISH = 1, CHARGE = 2;
    public static final long NONE = Long.MIN_VALUE;
    public static final PressureBank EMPTY = new PressureBank(0,0,NONE,NONE);

    public PressureBank {
        strokes = Math.clamp(strokes,0,SLOTS);
        grades &= (1 << strokes) - 1;
        wetMask &= grades;
    }

    public static PressureBank read(int packed, long previous, long latest) {
        return read(packed, previous, latest, 0);
    }

    public static PressureBank read(int packed, long previous, long latest, int wetMask) {
        return new PressureBank(packed & 15, packed >>> 4, previous, latest, wetMask);
    }

    public static PressureBank read(int packed) {
        return read(packed,NONE,NONE);
    }

    public int packed() { return strokes | grades << 4; }

    public boolean full() { return strokes == SLOTS; }

    public int energyJ() {
        return strokes * Expansion.STANDARD_J
                + Integer.bitCount(grades) * (Expansion.EXPANDED_J-Expansion.STANDARD_J);
    }

    public int analog() { return Math.ceilDiv(energyJ() * 15,Expansion.BATCH_J); }

    public boolean expanded(int slot) {
        return slot>=0 && slot<strokes && (grades & (1 << slot)) != 0;
    }

    public boolean canCondense() { return (wetMask & 1) != 0; }

    public PressureBank fill(int joules) { return fill(joules, false); }

    public PressureBank fill(int joules, boolean wet) {
        if (full() || joules!=Expansion.STANDARD_J && joules!=Expansion.EXPANDED_J) return this;
        int high = joules==Expansion.EXPANDED_J ? (1 << strokes) : 0;
        return new PressureBank(strokes+1, grades | high, previous, latest, wetMask | (wet ? high : 0));
    }

    public boolean recovering(long tick) {
        // Each valve can fire once in a sliding half-second. No double
        // delivery across a round-numbered tick, pause, or reload.
        return previous!=NONE && previous<=tick && previous>tick-RECOVERY_TICKS;
    }

    /// The second seat is for surge demand when no live boiler is free.
    public boolean secondValve(long tick) {
        return latest!=NONE && latest<=tick && latest>tick-RECOVERY_TICKS;
    }

    public int peek(long tick) {
        return strokes==0 || recovering(tick) ? 0 : Expansion.delivered(expanded(0));
    }

    public PressureBank release(long tick) {
        if (peek(tick)==0) return this;
        return new PressureBank(strokes-1, grades>>>1, latest<=tick ? latest : NONE, tick, wetMask>>>1);
    }
}
