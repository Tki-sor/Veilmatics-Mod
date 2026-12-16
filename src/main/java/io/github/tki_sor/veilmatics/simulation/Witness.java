package io.github.tki_sor.veilmatics.simulation;

/// A coincidence relay is not an accumulating counter. Each line may have only
/// one outstanding proof. A second A (or B) before its counterpart is an alarm,
/// not credit toward the next batch. Simultaneous edges share one time bin.
public record Witness(Mode mode, int beats, int first, int left, int stroke, boolean sealed, Trip trip) {
    public enum Mode {
        TOGETHER, ORDERED, LIVE, HOLD;
        public boolean timed() { return this == TOGETHER || this == ORDERED; }
    }
    public enum Trip { NONE, LATE_A, LATE_B, B_FIRST, SAME_TICK, DOUBLE_A, DOUBLE_B, CROWDED, LOST }
    public static final int A = 1, B = 2, RESET = 4;
    public static final int STEP = BeltTransfer.STANDARD_TICKS, MAX = 64, PULSE = 2;
    public static final Witness DEFAULT = parked(Mode.TOGETHER, 5);

    private static final Mode[] MODES = Mode.values();
    private static final Trip[] TRIPS = Trip.values();

    public static Witness parked(Mode mode, int beats) {
        return new Witness(mode, Math.clamp(beats, 1, MAX), 0, 0, 0, false, Trip.NONE);
    }

    public int window() { return beats * STEP; }
    public boolean tripped() { return trip != Trip.NONE; }
    public boolean passing() { return !tripped() && (sealed || stroke > PULSE); }
    public boolean moving() { return first != 0 || stroke != 0; }
    public int signal() { return passing() ? 15 : tripped() ? 14 : first * 5; }

    public Witness clear() { return parked(mode, beats); }
    public Witness knob(int delta) {
        return parked(MODES[Math.floorMod(mode.ordinal() + delta, MODES.length)], beats);
    }

    private Witness fault(Trip code) {
        return new Witness(mode, beats, 0, 0, 0, false, code);
    }

    private Witness contact(boolean value) {
        return sealed == value ? this : new Witness(mode, beats, 0, 0, 0, value, Trip.NONE);
    }

    /// One completed game tick. 'high' is its resting contact level, 'edges'
    /// the OR of rising edges seen during it. A reset has priority even if its
    /// contact has dropped again by the end of the tick.
    public Witness tick(int high, int edges, boolean connected) {
        if (!connected) {
            if (tripped()) return this;
            return moving() || mode == Mode.HOLD && sealed ? fault(Trip.LOST) : contact(false);
        }
        if (((high | edges) & RESET) != 0) return clear();
        if (tripped()) return this;
        if (mode == Mode.LIVE) return contact((high & 3) == 3);
        if (mode == Mode.HOLD) return contact(((high | edges) & B) == 0 && (sealed || (edges & A) != 0));

        int rising = edges & 3;
        int decay = Math.max(0, stroke - 1);
        if (first == 0) {
            if (rising == 0) return stroke == 0 ? this : new Witness(mode, beats, 0, 0, decay, false, Trip.NONE);
            if (rising == 3) return mode == Mode.ORDERED ? fault(Trip.SAME_TICK) : release(decay);
            if (mode == Mode.ORDERED && rising == B) return fault(Trip.B_FIRST);
            return new Witness(mode, beats, rising, window(), decay, false, Trip.NONE);
        }

        if ((rising & first) != 0) return fault(first == A ? Trip.DOUBLE_A : Trip.DOUBLE_B);
        // A mate landing precisely on the last notch is still on time.
        if (rising != 0) return release(decay);
        if (left <= 1) return fault(first == A ? Trip.LATE_B : Trip.LATE_A);
        return new Witness(mode, beats, first, left - 1, decay, false, Trip.NONE);
    }

    private Witness release(int decay) {
        return decay > 0 ? fault(Trip.CROWDED) : new Witness(mode, beats, 0, 0, PULSE * 2, false, Trip.NONE);
    }

    /// All visible state fits in 28 bits. No source coordinates, item details
    /// or wall clock are part of a saved contact.
    public int packed() {
        return mode.ordinal() | (beats - 1) << 2 | first << 8 | left << 10 | stroke << 20
                | (sealed ? 1 << 23 : 0) | trip.ordinal() << 24;
    }

    public static Witness restore(int bits) {
        var mode = MODES[bits & 3];
        int beats = 1 + (bits >>> 2 & 63);
        int first = bits >>> 8 & 3, left = bits >>> 10 & 1023, stroke = bits >>> 20 & 7, fault = bits >>> 24;
        boolean sealed = (bits & 1 << 23) != 0;
        if (fault >= TRIPS.length || first > B || first == B && mode == Mode.ORDERED
                || (left == 0) != (first == 0) || left > beats * STEP || stroke > PULSE * 2
                || mode.timed() && sealed || !mode.timed() && (left != 0 || stroke != 0)
                || fault != 0 && (left != 0 || stroke != 0 || sealed))
            return parked(mode, beats).fault(Trip.LOST);
        return new Witness(mode, beats, first, left, stroke, sealed, TRIPS[fault]);
    }
}
