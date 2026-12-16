package io.github.tki_sor.veilmatics.simulation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/// A single-product test strip in server ticks. A handoff counts only in
/// the bucket containing that tick. Never sum overlapping 4-second windows.
public final class TrialDial {
    public static final int COLUMNS = 10, QUICK = 200, MINUTE = 1_200, LOOK = 10;
    private static final int MAX = 10_000_000;

    public enum Delay { NONE, INPUT, OUTPUT, POWER, WATER, PAUSED, SHAFT, IDLE }
    public record Mark(int pieces, int joules) {
        public Mark {
            if (pieces < 0 || pieces > MAX || joules < 0 || joules > MAX)
                throw new IllegalArgumentException("Clock reading outside range");
        }
    }

    public record Strip(int product, boolean wired, List<Mark> marks,
                        Delay why, int samples, int held, int missing, int materialHits) {
        public static final Strip ABSENT = new Strip(0, false, List.of(), Delay.NONE, 0, 0, 0, 0);

        public Strip {
            marks = List.copyOf(marks);
            if (product < 0 || !marks.isEmpty() && marks.size() != COLUMNS
                    || samples < 0 || samples > MINUTE / LOOK || held < 0 || held > samples
                    || missing < 0 || materialHits < 0 || materialHits > held
                    || (held == 0) != (why == Delay.NONE)
                    || (missing == 0) != (materialHits == 0) || missing > 0 && why != Delay.INPUT)
                throw new IllegalArgumentException("Invalid test strip");
        }

        public boolean present() { return !marks.isEmpty(); }
        public int pieces() {
            int n = 0;
            for (var m : marks) n += m.pieces;
            return n;
        }
        public int joules() {
            int n = 0;
            for (var m : marks) n += m.joules;
            return n;
        }
        public int meanWatts(int ticks) {
            return wired && ticks > 0 ? (int) (20L * joules() / ticks) : -1;
        }
    }

    private final int duration;
    private boolean wired;
    private final int[] units = new int[COLUMNS], work = new int[COLUMNS];
    private final int[] pauses = new int[Delay.values().length];
    private final Map<Integer, Integer> deficits = new HashMap<>();
    private int code, samples, lastLook = -1;

    public TrialDial(int duration, int item, boolean wired) {
        if (!duration(duration) || item < 0) throw new IllegalArgumentException("Clock setup");
        this.duration = duration;
        this.code = item;
        this.wired = wired;
    }

    public static boolean duration(int ticks) { return ticks == QUICK || ticks == MINUTE; }

    /// Tick 0 is the first whole tick after pressing Start.
    private int index(int tick) { return tick < 0 || tick >= duration ? -1 : tick / (duration / COLUMNS); }

    /// An unprimed machine can acquire a product. Changing to another
    /// product halfway through must invalidate the measurement.
    public boolean product(int item) {
        if (item == 0) return true;
        if (item < 0 || code != 0 && code != item) return false;
        code = item;
        return true;
    }

    public boolean collect(int tick, int item, int added) {
        int i = index(tick);
        if (i < 0 || added == 0) return true;
        if (item <= 0 || added < 0 || added > MAX - units[i] || !product(item)) return false;
        units[i] += added;
        return true;
    }

    public boolean receive(int tick, int joules) {
        int i = index(tick);
        if (i < 0 || joules == 0) return true;
        if (joules < 0 || joules > MAX - work[i]) return false;
        wired = true;
        work[i] += joules;
        return true;
    }

    /// Only this workstation's state is sampled. "15 of 120 checks" is
    /// not a claim that the whole line stood still for exactly 7.5 seconds.
    public void glance(int tick, Delay pause, int needed) {
        if (index(tick) < 0 || tick % LOOK != LOOK - 1 || tick <= lastLook) return;
        lastLook = tick;
        samples++;
        pauses[pause.ordinal()]++;
        if (pause == Delay.INPUT && needed > 0) deficits.merge(needed, 1, Integer::sum);
    }

    public Strip snapshot() {
        var marks = new ArrayList<Mark>(COLUMNS);
        for (int i = 0; i < COLUMNS; i++) marks.add(new Mark(units[i], work[i]));
        Delay why = Delay.NONE;
        int peak = 0, need = 0, hits = 0;
        for (var delay : Delay.values()) if (delay != Delay.NONE && pauses[delay.ordinal()] > peak) {
            why = delay;
            peak = pauses[delay.ordinal()];
        }
        if (why == Delay.INPUT) for (var entry : deficits.entrySet()) {
            if (entry.getValue() > hits || entry.getValue() == hits && entry.getKey() < need) {
                hits = entry.getValue();
                need = entry.getKey();
            }
        }
        return new Strip(code, wired, marks, why, samples, peak, need, hits);
    }
}
