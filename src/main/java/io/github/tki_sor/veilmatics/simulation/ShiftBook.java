package io.github.tki_sor.veilmatics.simulation;

import java.util.Arrays;
import java.util.List;

/// One physical machine, one game minute. Column n always covers the half-open
/// five-second interval [n*100,(n+1)*100). Never add a moving average to an
/// accumulating counter: only the successful payment and product callbacks
/// can change these totals. Nonmatching products have their own tally.
public final class ShiftBook {
    public static final int BINS = 12, WIDTH = 5 * Electrical.TICKS_PER_SECOND, PERIOD = BINS * WIDTH;
    public static final int IDLE = 0, RUN = 1, MET = 2, SHORT = 3, HALTED = 4, LOST = 5;
    public static final int PRESSED = 1, ALLOY = 2, BATH = 3, ASSEMBLY = 4;
    public static final int MAX_GOAL = 999, MAX_BUCKET = 1_000_000;
    public static final int MODEL = 0, MARK = 1, TARGET = 2, AGE = 3;
    public static final int PIECES = 4, OTHER = PIECES + BINS, JOBS = OTHER + BINS, JOULES = JOBS + BINS;
    public static final int SIZE = JOULES + BINS;
    private final int[] register = new int[SIZE];
    private int count, other, energy;

    public int station() { return register[MODEL]; }
    public int mark() { return register[MARK]; }
    public int goal() { return register[TARGET]; }
    public boolean running() { return mark() == RUN; }
    public int count() { return count; }
    public int other() { return other; }
    public int joules() { return energy; }
    public int age() { return register[AGE]; }
    public int at(int key) { return register[key]; }
    public int comparator() { return goal() <= 0 ? 0 : Math.min(15, count * 15 / goal()); }

    public void begin(int station, int goal) {
        if (station < PRESSED || station > ASSEMBLY || goal <= 0 || goal > MAX_GOAL)
            throw new IllegalArgumentException("Bad shift parameters");
        Arrays.fill(register, 0);
        count = other = energy = 0;
        register[MODEL] = station;
        register[TARGET] = goal;
        register[MARK] = RUN;
    }

    public void advance(int elapsed) {
        if (running()) register[AGE] = Math.clamp(elapsed, age(), PERIOD);
    }

    public void end(int cause, int elapsed) {
        if (!running()) return;
        advance(elapsed);
        register[MARK] = cause == LOST ? LOST : cause == HALTED || age() != PERIOD ? HALTED : count >= goal() ? MET : SHORT;
    }

    public boolean activeAt(int tick) { return running() && tick >= 0 && tick < PERIOD; }

    public void powered(int tick, int delivered) {
        if (!activeAt(tick) || delivered <= 0) return;
        int address = JOULES + tick / WIDTH;
        if (delivered > MAX_BUCKET - register[address]) {
            end(LOST, tick + 1);
            return;
        }
        advance(tick + 1);
        register[address] += delivered;
        energy += delivered;
    }

    public void finished(int tick, boolean matched, int pieces) {
        if (!activeAt(tick) || pieces <= 0) return;
        int bin = tick / WIDTH;
        int address = (matched ? PIECES : OTHER) + bin;
        if (pieces > MAX_BUCKET - register[address] || register[JOBS + bin] == MAX_BUCKET) {
            end(LOST, tick + 1);
            return;
        }
        advance(tick + 1);
        register[JOBS + bin]++;
        register[address] += pieces;
        if (matched) count += pieces;
        else other += pieces;
    }

    public List<Integer> sheet() {
        return Arrays.stream(register).boxed().toList();
    }

    public static boolean valid(List<Integer> sheet) {
        if (sheet.size() != SIZE || sheet.get(MODEL) < PRESSED || sheet.get(MODEL) > ASSEMBLY
                || sheet.get(MARK) < RUN || sheet.get(MARK) > LOST
                || sheet.get(TARGET) < 1 || sheet.get(TARGET) > MAX_GOAL
                || sheet.get(AGE) < 0 || sheet.get(AGE) > PERIOD) return false;
        int total = 0;
        for (int bin = 0; bin < BINS; bin++) {
            int parts = sheet.get(PIECES + bin);
            int extra = sheet.get(OTHER + bin);
            int paid = sheet.get(JOULES + bin);
            int jobs = sheet.get(JOBS + bin);
            if (parts < 0 || parts > MAX_BUCKET || extra < 0 || extra > MAX_BUCKET
                    || jobs < 0 || jobs > MAX_BUCKET || paid < 0 || paid > MAX_BUCKET
                    || jobs > parts + extra || jobs == 0 && parts + extra > 0
                    || bin * WIDTH >= sheet.get(AGE) && (parts + extra + jobs + paid) != 0) return false;
            total += parts;
        }
        int outcome = sheet.get(MARK);
        return outcome != MET && outcome != SHORT || sheet.get(AGE) == PERIOD
                && (outcome == MET) == (total >= sheet.get(TARGET));
    }

    /// Reloaded clocks must never turn an unseen span into a zero-yield shift.
    public boolean restore(List<Integer> sheet) {
        if (!valid(sheet)) return false;
        count = other = energy = 0;
        for (int k = 0; k < SIZE; k++) register[k] = sheet.get(k);
        for (int k = 0; k < BINS; k++) {
            count += register[PIECES + k];
            other += register[OTHER + k];
            energy += register[JOULES + k];
        }
        if (running()) register[MARK] = LOST;
        return true;
    }
}
