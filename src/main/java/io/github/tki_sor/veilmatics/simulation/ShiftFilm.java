package io.github.tki_sor.veilmatics.simulation;

import java.util.List;

/// Paper has two resolutions. Each punched tooth captures one observation;
/// the signed totals on a card are only known at the end of a five-second
/// column. Do not invent times for the individual pieces between those edges.
public final class ShiftFilm {
    public static final int DRY = 1, JAM = 2;
    private static final int STANDARD_TARGET = 24;
    private final List<Integer> columns, punches;
    private final int[] counted = new int[ShiftBook.BINS + 1];
    private final int[] work = new int[ShiftBook.BINS + 1];
    private final int[] offGrade = new int[ShiftBook.BINS + 1];
    private int largeLot, largeEnergy;

    public ShiftFilm(List<Integer> columns, List<Integer> punches) {
        this.columns = List.copyOf(columns);
        this.punches = List.copyOf(punches);
        for (int i = 0; i < ShiftBook.BINS; ++i) {
            int pieces = at(ShiftBook.PIECES, i), others = at(ShiftBook.OTHER, i), energy = at(ShiftBook.JOULES, i);
            counted[i+1] = counted[i] + pieces;
            offGrade[i+1] = offGrade[i] + others;
            work[i+1] = work[i] + energy;
            largeLot = Math.max(largeLot, pieces + others);
            largeEnergy = Math.max(largeEnergy, energy);
        }
    }

    /// A rehearsal with a fed etching cell. Interruptions start at stroke
    /// boundaries: an empty water chamber from 12–20 s and a full return
    /// mouth from 34–40 s. These are exercise settings, not inferred fouls.
    public static ShiftFilm example(int stops) {
        var book = new ShiftBook();
        var teeth = new ShiftStrip();
        book.begin(ShiftBook.BATH, STANDARD_TARGET);
        int progress = 0;
        for (int tick = 0; tick < ShiftBook.PERIOD; tick++) {
            int second = tick / Electrical.TICKS_PER_SECOND;
            int state = (stops & DRY) != 0 && second >= 12 && second < 20 ? ShiftStrip.DRY
                    : (stops & JAM) != 0 && second >= 34 && second < 40 ? ShiftStrip.JAM : ShiftStrip.RUN;
            int stamp = ShiftStrip.index(tick);
            if (stamp >= 0) teeth.stamp(stamp, state);
            if (state != ShiftStrip.RUN) continue;
            int next = progress + 1;
            book.powered(tick, next * Electrical.ELECTROLYSIS_J / Electrical.WORKSHOP_TICKS
                    - progress * Electrical.ELECTROLYSIS_J / Electrical.WORKSHOP_TICKS);
            if (next == Electrical.WORKSHOP_TICKS) {
                book.finished(tick, true, 1);
                next = 0;
            }
            progress = next;
        }
        book.end(ShiftBook.MET, ShiftBook.PERIOD);
        return new ShiftFilm(book.sheet(), teeth.marks());
    }

    public int at(int field, int bin) { return columns.get(field + bin); }
    public int target() { return columns.get(ShiftBook.TARGET); }
    public int model() { return columns.get(ShiftBook.MODEL); }
    public int verdict() { return columns.get(ShiftBook.MARK); }
    public int age() { return columns.get(ShiftBook.AGE); }
    public int peak(boolean energy) { return Math.max(1, energy ? largeEnergy : largeLot); }
    public int observed(int sample) {
        return sample < 0 || sample >= punches.size() ? 0 : punches.get(sample);
    }

    public int stampedThrough(int tick) {
        return tick >= age() ? Math.ceilDiv(age(), ShiftBook.WIDTH) : Math.max(0, tick / ShiftBook.WIDTH);
    }
    public int counted(int tick) { return counted[stampedThrough(tick)]; }
    public int energy(int tick) { return work[stampedThrough(tick)]; }
    public int others(int tick) { return offGrade[stampedThrough(tick)]; }

    /// Stop only on a new incident; consecutive identical punches are one event.
    public int find(int from, int direction) {
        int step = direction < 0 ? -1 : 1;
        for (int i = 1; i <= ShiftStrip.SIZE; ++i) {
            int at = Math.floorMod(from + step * i, ShiftStrip.SIZE);
            int value = observed(at);
            if (ShiftStrip.alert(value) && value != observed(at - 1)) return at;
        }
        return -1;
    }
}
