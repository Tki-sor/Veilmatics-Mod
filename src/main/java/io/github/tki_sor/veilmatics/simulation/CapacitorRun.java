package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.Electrical.*;

/// An isolated bank during an outage. One regulated box feeds the original
/// line. A second line takes whole 4 kJ cards at its own connection; when
/// the last card runs out only the box's internal reserve remains. Both the
/// workshop exhibit and the freely editable JEI plot read this projection.
public final class CapacitorRun {
    public static final int WIDTH = 4, PORT = WIDTH;
    private static final int CELLS = WIDTH * WIDTH;
    private static final int CARDS = ACCUMULATOR_J / STORAGE_STEP_J;
    private static final int BEATS = TICKS_PER_SECOND / PowerWindow.TICKS;
    private final int layout, watts;
    private final int[] order = new int[CELLS];
    private final int[] rank = new int[CELLS];
    private final byte[] stock;
    public final int banks, sizeJ, fillSeconds, dualSeconds, seconds;

    /// Four columns, read from the box at the left. A top contact reaches
    /// the uppermost cabinet in that column, never jumping a broken link.
    public static int contact(int layout, int column) {
        if (column >= 0 && column < WIDTH)
            for (int i = column; i < CELLS; i += WIDTH)
                if ((layout & (1 << i)) != 0) return i;
        return -1;
    }

    public CapacitorRun(int layout, int column, int watts) {
        if (watts <= 0 || watts > DISCHARGE_W || ACCUMULATOR_J % (2 * watts) != 0)
            throw new IllegalArgumentException("Unsupported feeder rating: " + watts);
        this.layout = layout;
        this.watts = watts;
        banks = visit(PORT, order, rank);
        sizeJ = (banks + 1) * ACCUMULATOR_J;
        fillSeconds = sizeJ / CHARGE_W;
        int tap = contact(layout, column);
        dualSeconds = tap < 0 || rank[tap] == 0 ? 0 : banks * ACCUMULATOR_J / (watts * 2);
        seconds = fillSeconds + (dualSeconds > 0 ? dualSeconds + ACCUMULATOR_J / watts : sizeJ / watts);

        // One row per card, not per frame. The tap takes the nearest card
        // when a draw begins. The box refills from the far end after paying.
        stock = new byte[(banks * CARDS + 1) * CELLS];
        for (int i = 0; i < banks; i++) stock[order[i]] = CARDS;
        int[] feeder = new int[CELLS];
        if (dualSeconds > 0) visit(tap, feeder, new int[CELLS]);
        int far = banks - 1, near = 0;
        for (int i = 0; i < banks * CARDS; i++) {
            int before = i * CELLS, after = before + CELLS;
            System.arraycopy(stock, before, stock, after, CELLS);
            if (dualSeconds > 0 && (i & 1) == 0) {
                while (stock[after + feeder[near]] == 0) near++;
                stock[after + feeder[near]]--;
            } else {
                while (stock[after + order[far]] == 0) far--;
                stock[after + order[far]]--;
            }
        }
    }

    private int visit(int anchor, int[] queue, int[] distance) {
        int n = include(anchor, queue, distance, 0);
        for (int i = 0; i < n; i++) {
            int p = queue[i];
            if (p >= WIDTH) n = include(p - WIDTH, queue, distance, n);
            if (p < CELLS - WIDTH) n = include(p + WIDTH, queue, distance, n);
            if (p % WIDTH > 0) n = include(p - 1, queue, distance, n);
            if (p % WIDTH + 1 < WIDTH) n = include(p + 1, queue, distance, n);
        }
        return n;
    }

    private int include(int i, int[] queue, int[] distance, int n) {
        if ((layout & (1 << i)) == 0 || distance[i] != 0) return n;
        queue[n] = i;
        distance[i] = n + 1;
        return n + 1;
    }

    public boolean wired(int index) { return rank[index] > 0; }

    /// Signed time in 10-tick power windows, zero at full charge.
    public int beat(double phase) { return (int) (phase * seconds * BEATS) - fillSeconds * BEATS; }

    public boolean feeding(int beat) { return beat >= 0 && beat < dualSeconds * BEATS; }

    public int storedJ(int beat) {
        if (beat <= 0) return Math.max(0, sizeJ + beat * CHARGE_W / BEATS);
        return Math.max(0, sizeJ - (beat + Math.min(beat, dualSeconds * BEATS)) * watts / BEATS);
    }

    public int boxJ(int beat) {
        if (beat <= 0) {
            int paid = storedJ(beat);
            return Math.min(paid, ACCUMULATOR_J - Math.floorMod(-paid, STORAGE_STEP_J));
        }
        int draw = beat * watts / BEATS;
        int shared = (dualSeconds > 0 ? dualSeconds * watts : sizeJ - ACCUMULATOR_J);
        int refill = Math.min(draw / STORAGE_STEP_J * STORAGE_STEP_J, shared);
        return Math.max(0, ACCUMULATOR_J + refill - draw);
    }

    public int heldJ(int beat) {
        if (beat <= 0 || !feeding(beat)) return 0;
        return Math.floorMod(-beat * watts / BEATS, STORAGE_STEP_J);
    }

    public int bankJ(int index, int beat) {
        if (!wired(index)) return 0;
        if (beat <= 0)
            return Math.clamp(Math.ceilDiv(storedJ(beat), STORAGE_STEP_J) * STORAGE_STEP_J
                    - rank[index] * ACCUMULATOR_J, 0, ACCUMULATOR_J);
        int draw = beat * watts / BEATS;
        int cards = draw / STORAGE_STEP_J;
        if (dualSeconds > 0) cards += Math.ceilDiv(draw, STORAGE_STEP_J);
        return stock[Math.min(cards, banks * CARDS) * CELLS + index] * STORAGE_STEP_J;
    }
}
