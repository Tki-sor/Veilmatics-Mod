package io.github.tki_sor.veilmatics.simulation;

/// The path belongs to the shipment, not to its destination. One byte per
/// straight run leaves both the save and the update packet independent of how
/// many empty blocks the signal crosses. A changed mirror cannot redirect cargo.
public record PrismFlight(int code) {
    public static final int LEG = 16, MIRRORS = 3, RANGE = 48, BATCH = 8;
    public static final int HANDOFF = 4, PER_BLOCK = 2, TURN = 4;
    public static final int CELL_J = Electrical.CELL_BATCH_J;
    public static final int MAX_COST_J = cost(RANGE, MIRRORS, 64);
    public static final PrismFlight EMPTY = new PrismFlight(0);

    public PrismFlight {
        int length = 0, axis = -1;
        for (int rest = code; rest != 0; rest >>>= 8) {
            int face = (rest & 7) - 1;
            int blocks = (rest >>> 3 & 31) + 1;
            length += blocks;
            if (face < 0 || face > 5 || face / 2 == axis || blocks > LEG || length > RANGE)
                throw new IllegalArgumentException("Bad moon path");
            axis = face / 2;
        }
    }

    public PrismFlight extend(int face, int blocks) {
        int n = legs();
        if (n > MIRRORS || face < 0 || face > 5 || blocks < 1 || blocks > LEG)
            throw new IllegalArgumentException("Bad moon segment");
        return new PrismFlight(code | ((blocks - 1) << 3 | face + 1) << (n * 8));
    }

    public int legs() { return 4 - Integer.numberOfLeadingZeros(code) / 8; }

    public int face(int leg) { return (code >>> (8 * leg) & 7) - 1; }

    public int span(int leg) { return (code >>> (8 * leg + 3) & 31) + 1; }

    public int distance() {
        int total = 0;
        for (int i = 0, n = legs(); i < n; i++) total += span(i);
        return total;
    }

    public int turns() { return Math.max(0, legs() - 1); }

    public int ticks() {
        return code == 0 ? 0 : travelTicks(distance(), turns());
    }

    public static int travelTicks(int distance, int turns) {
        return HANDOFF * 2 + distance * PER_BLOCK + turns * TURN;
    }

    public int joules(int articles) {
        if (code == 0 || articles < 1 || articles > 64) throw new IllegalArgumentException("Bad moon order");
        return cost(distance(), turns(), articles);
    }

    private static int cost(int span, int bends, int articles) {
        return 500 + 100 * span + 350 * bends + 50 * articles;
    }

    /// The leading edge dwells at every real prism, including vertical turns.
    /// Both the in-world renderer and the workshop chart share this clock.
    public float distanceAt(float age) {
        float stroke = Math.max(age - HANDOFF, 0);
        int passed = 0;
        for (int i = 0, n = legs(); i < n; i++) {
            int blocks = span(i);
            if (stroke <= blocks * PER_BLOCK) return passed + stroke / PER_BLOCK;
            passed += blocks;
            stroke -= blocks * PER_BLOCK + TURN;
            if (stroke < 0) break;
        }
        return passed;
    }
}
