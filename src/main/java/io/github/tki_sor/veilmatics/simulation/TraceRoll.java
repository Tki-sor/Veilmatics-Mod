package io.github.tki_sor.veilmatics.simulation;

import java.util.ArrayList;
import java.util.List;

/// A sealed contact chart. The first point is an observation, not an edge.
/// Every further point holds a time offset and the four absolute 0..15 readings.
/// Distinct changes in the same game tick retain their arrival order.
public record TraceRoll(List<Integer> points, int ticks, End end) {
    public static final int CHANNELS = 4;
    public static final int DURATION = 60 * Electrical.TICKS_PER_SECOND;
    public static final int CAPACITY = 128;
    public static final int MAX_WORD = DURATION << 16 | 0xffff;
    public static final TraceRoll BLANK = new TraceRoll(List.of(0), 0, End.EMPTY);

    public enum End {
        EMPTY, STOP, LIMIT, FULL, COPY, BREAK, SPLICE, SAMPLE, HYDRAULIC;
        private static final End[] ALL = values();
    }

    public TraceRoll {
        points = List.copyOf(points);
        if (!valid(points, ticks, end)) throw new IllegalArgumentException("Malformed contact chart");
    }

    private static boolean valid(List<Integer> points, int ticks, End end) {
        if (points.isEmpty() || points.size() > CAPACITY || ticks < 0 || ticks > DURATION
                || end == null || points.getFirst() >>> 16 != 0) return false;
        if (end == End.EMPTY) return points.size() == 1 && points.getFirst() == 0 && ticks == 0;
        int previous = -1, levels = -1;
        for (int point : points) {
            int t = point >>> 16, next = point & 0xffff;
            if (t < previous || t > ticks || next == levels) return false;
            previous = t;
            levels = next;
        }
        return true;
    }

    /// Just the four most recent pen positions for the visible paper overhang.
    /// This is not a time axis. Only an operator opening the roll gets the dates.
    private static long tail(List<Integer> points) {
        long recent = 0;
        for (int i = points.size() - 4; i < points.size(); i++) {
            recent = (recent << 16) | (points.get(Math.max(0, i)) & 0xffffL);
        }
        return recent;
    }

    public long tail() { return tail(points); }

    /// The wire form is a bounded sequence of small integers. Neither block
    /// identities, inventory data nor an absolute time or position travel.
    public List<Integer> pack() {
        var encoded = new ArrayList<Integer>(points.size() + 1);
        encoded.add(ticks << 8 | end.ordinal());
        encoded.addAll(points);
        return List.copyOf(encoded);
    }

    public static TraceRoll unpack(List<Integer> encoded) {
        if (encoded.size() < 2 || encoded.size() > CAPACITY + 1) return BLANK;
        int first = encoded.getFirst(), index = first & 255, ticks = first >>> 8;
        if (index >= End.ALL.length) return BLANK;
        var points = encoded.subList(1, encoded.size());
        var end = End.ALL[index];
        return valid(points, ticks, end) ? new TraceRoll(points, ticks, end) : BLANK;
    }

    public boolean blank() { return end == End.EMPTY; }
    public int changes() { return points.size() - 1; }
    public int time(int index) { return points.get(index) >>> 16; }
    public int levels(int index) { return points.get(index) & 0xffff; }
    public int level(int index, int side) { return levels(index) >>> (4 * side) & 15; }
    public boolean moved(int index, int side) { return index > 0 && level(index, side) != level(index - 1, side); }

    /// The last reading at a time wins on paper. Single-step remains able
    /// to look at the individual contacts that preceded it.
    public int indexAt(int tick) {
        int low = 0, high = changes();
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (time(mid) <= tick) low = mid;
            else high = mid - 1;
        }
        return low;
    }

    /// Integrate the actual high intervals, not the width of the ink on screen.
    /// Rises count only zero-to-positive transitions, never analog adjustments.
    public record Span(int high, int rises, int peak) {}
    public Span measure(int side, int a, int b) {
        int start = Math.clamp(Math.min(a,b), 0, ticks);
        int stop = Math.clamp(Math.max(a,b), 0, ticks);
        int begin = indexAt(start);
        int high = 0, rises = 0, peak = level(begin, side);
        int previous = peak, cursor = start;
        for (int i = begin + 1; i <= changes() && time(i) <= stop; i++) {
            int t = time(i), level = level(i, side);
            if (previous > 0) high += t - cursor;
            else if (level > 0) rises++;
            peak = Math.max(peak, level);
            previous = level;
            cursor = t;
        }
        if (previous > 0) high += stop - cursor;
        return new Span(high, rises, peak);
    }

    /// One writer exists only while the recorder is running. The operator
    /// can tear off any number of copies without advancing the stylus.
    public static final class Writer {
        private final long start;
        private final ArrayList<Integer> points = new ArrayList<>(CAPACITY);

        public Writer(long start, int initial) {
            this.start = start;
            points.add(initial & 0xffff);
        }

        public int elapsed(long now) { return Math.clamp(now - start, 0, DURATION); }
        public long tail() { return TraceRoll.tail(points); }
        public int last() { return points.getLast() & 0xffff; }
        public int changes() { return points.size() - 1; }
        public boolean full() { return points.size() == CAPACITY; }
        public boolean overdue(long now) { return elapsed(now) >= DURATION; }

        public boolean sample(long now, int levels) {
            int t = elapsed(now);
            if (full() || t >= DURATION || t < (points.getLast() >>> 16)
                    || (levels & 0xffff) == last()) return false;
            points.add(t << 16 | (levels & 0xffff));
            return true;
        }

        public TraceRoll tear(long now, End reason) {
            int t = Math.max(elapsed(now), points.getLast() >>> 16);
            return new TraceRoll(points, t, full() ? End.FULL : t == DURATION ? End.LIMIT : reason);
        }
    }
}
