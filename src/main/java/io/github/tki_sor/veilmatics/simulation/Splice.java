package io.github.tki_sor.veilmatics.simulation;

import java.util.ArrayList;
import java.util.Optional;

/// The editor cuts between contact changes, not between pixels. Every retained
/// state gets the same dwell it had on a real 1x deck, including bursts that
/// arrived within a single tick. Two adjacent high levels stay high unless
/// the operator inserts a rest. Inputs are never written back.
public record Splice(Trim a, Trim b, Order order, int lead) {
    public enum Order { AB, BA, MIX }
    public enum Error { NONE, EMPTY, TIME, POINTS, BOTH }
    public record Cut(TraceRoll roll, Error error, int ticks, int points,
                      int firstEnd, int secondStart, int tied) {
        public boolean ready() { return error == Error.NONE; }
    }

    private static final Order[] ORDERS = Order.values();
    private static final int[] RESTS = {0, 1, 2, 4, 8, 10, 20, 40};
    private static final int BITS = 22, MASK = (1 << BITS) - 1;

    /// Lanes correspond to the original scan. Mask them before turning the
    /// terminals so that the labelled mute keys never change identity.
    public record Trim(int first, int last, int turn, boolean reverse, int lanes, boolean active) {
        public static Trim full(TraceRoll source) {
            return new Trim(0, source.changes(), 0, false, 15, !source.blank());
        }

        boolean valid(TraceRoll source) {
            return first >= 0 && first <= last && last <= source.changes()
                    && turn >= 0 && turn < 4 && lanes > 0 && lanes <= 15
                    && (!source.blank() || !active);
        }

        public Trim press() { return new Trim(first, last, turn, reverse, lanes, !active); }
        public Trim rewind() { return new Trim(first, last, turn, !reverse, lanes, active); }
        public Trim route() { return new Trim(first, last, (turn + 1) & 3, reverse, lanes, active); }
        public Trim mute(int lane) {
            int bit = 1 << lane;
            if (bit == lanes && active) return press();
            int next = active ? lanes ^ bit : bit;
            return new Trim(first, last, turn, reverse, next, true);
        }
        public Trim clip(boolean end, int index, int max) {
            return end ? new Trim(first, Math.clamp(index, first, max), turn, reverse, lanes, active)
                    : new Trim(Math.clamp(index, 0, last), last, turn, reverse, lanes, active);
        }

        private int word() {
            return first | (last << 7) | (turn << 14) | (reverse ? 1 << 16 : 0)
                    | (lanes << 17) | (active ? 1 << 21 : 0);
        }
        private static Trim read(int bits) {
            return new Trim(bits & 127, (bits >>> 7) & 127, (bits >>> 14) & 3,
                    ((bits >>> 16) & 1) != 0, (bits >>> 17) & 15, ((bits >>> 21) & 1) != 0);
        }
    }

    public static Splice initial(TraceRoll a, TraceRoll b) {
        return new Splice(Trim.full(a), Trim.full(b), Order.AB, 0);
    }

    public Splice set(boolean right, Trim next) {
        return right ? new Splice(a, next, order, lead) : new Splice(next, b, order, lead);
    }

    public Splice arrange() {
        return new Splice(a, b, ORDERS[(order.ordinal() + 1) % ORDERS.length], lead);
    }

    public Splice delay(int step) {
        return new Splice(a, b, order, Math.floorMod(lead + step, RESTS.length));
    }

    public int rest() { return RESTS[lead]; }
    public static int notchCount() { return RESTS.length; }
    public static int longestRest() { return RESTS[RESTS.length - 1]; }
    public boolean paired() { return a.active && b.active; }

    /// The complete instruction fits in 49 bits. Neither chart, target
    /// position, inventory slot, output item nor player ID is client input.
    public long word() {
        return a.word() | ((long)b.word() << BITS) | ((long)order.ordinal() << (2 * BITS))
                | ((long)lead << (2 * BITS + 2));
    }

    public static Optional<Splice> read(long word, TraceRoll left, TraceRoll right) {
        int pick = (int)(word >>> (2 * BITS)) & 3;
        if (word >>> (2 * BITS + 5) != 0 || pick >= ORDERS.length) return Optional.empty();
        var a = Trim.read((int)word & MASK);
        var b = Trim.read((int)(word >>> BITS) & MASK);
        if (!a.valid(left) || !b.valid(right)) return Optional.empty();
        return Optional.of(new Splice(a, b, ORDERS[pick], (int)(word >>> (2 * BITS + 2))));
    }

    private static final class Track {
        private final int[] taps;
        private int length, duration, cursor, levels, begin;
        private int head, tail;

        Track(Playback reel, Trim trim) {
            int n = trim.active ? trim.last - trim.first + 1 : 0;
            taps = new int[n];
            int filter = 0;
            for (int i = 0; i < 4; i++)
                if ((trim.lanes & (1 << i)) != 0) filter |= 15 << (4 * ((i + trim.turn) & 3));
            for (int i = 0; i < n; i++) {
                int index = trim.reverse ? trim.last - i : trim.first + i;
                int drive = reel.drive(index, trim.turn) & filter;
                if (i == 0) head = drive;
                if (i == 0 || drive != tail) taps[length++] = duration << 16 | drive;
                tail = drive;
                duration += reel.dwell(index);
            }
        }

        int end() { return begin + duration; }
        private int advance(int now) {
            while (cursor < length && begin + (taps[cursor] >>> 16) <= now)
                levels = taps[cursor++] & 0xffff;
            if (now >= end()) {
                levels = 0;
                return Integer.MAX_VALUE;
            }
            return cursor < length ? begin + (taps[cursor] >>> 16) : end();
        }
    }

    private static int mix(int a, int b) {
        if (a == 0 || b == 0) return a | b;
        int signal = 0;
        for (int i = 0; i < 16; i += 4)
            signal |= Math.max(a & (15 << i), b & (15 << i));
        return signal;
    }

    public Cut cut(Playback left, Playback right) {
        if (!a.valid(left.sheet()) || !b.valid(right.sheet()) || (!a.active && !b.active))
            return new Cut(TraceRoll.BLANK, Error.EMPTY, 0, 0, -1, -1, 0);
        var x = new Track(left, a);
        var y = new Track(right, b);
        var first = order == Order.BA ? y : x;
        var second = order == Order.BA ? x : y;
        if (paired()) second.begin = rest() + (order == Order.MIX ? 0 : first.end());
        int total = Math.max(x.end(), y.end());
        var words = new ArrayList<Integer>();
        int prior = -1, tied = 0;
        if (paired() && second.begin == first.end())
            for (int i = 0; i < 4; i++)
                if (Playback.strength(first.tail, i) > 0 && Playback.strength(second.head, i) > 0) tied |= 1 << i;
        // Sweep only contact edges and clip ends. Simultaneous changes
        // affect a single state; a joined signal never produces a false rise.
        for (int t = 0; t < total; ) {
            int next = Math.min(x.advance(t), y.advance(t));
            int drive = mix(x.levels, y.levels);
            if (drive != prior) words.add(t << 16 | drive);
            prior = drive;
            t = next;
        }
        boolean time = total > TraceRoll.DURATION, points = words.size() > TraceRoll.CAPACITY;
        Error problem = time ? (points ? Error.BOTH : Error.TIME) : (points ? Error.POINTS : Error.NONE);
        var chart = problem == Error.NONE ? new TraceRoll(words, total, TraceRoll.End.SPLICE) : TraceRoll.BLANK;
        return new Cut(chart, problem, total, words.size(),
                paired() ? first.end() : -1, paired() ? second.begin : -1, tied);
    }
}
