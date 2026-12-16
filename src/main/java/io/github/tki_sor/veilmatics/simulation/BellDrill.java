package io.github.tki_sor.veilmatics.simulation;

/// One short commissioning run, sampled at the same rate as the actual
/// counters. The first three deliveries train the watch. Two missing lots
/// follow. A planned stop parks both alarms, but never invents a receipt.
public final class BellDrill {
    public static final int PERIOD = 2 * BeltTransfer.STANDARD_TICKS;
    public static final int CUT = PERIOD * 4;
    public static final int CLEAR = CUT + PERIOD * 2;
    public static final int RETURN = CLEAR + PERIOD / 2;
    public static final int TICKS = PERIOD * 10;
    public static final int WATCH_LINE = 3;
    private static final int INK = 4, COUNT = 1, FLAG = 2;

    /// The stamp is the fault retained by the physical first-out shutter.
    public enum Cause {
        WATER(FirstOut.DRY), POWER(FirstOut.DRIVE), JAM(FirstOut.JAM), BELT(0);

        private final int stamp;
        Cause(int stamp) { this.stamp = stamp; }
        public Cause next() { return switch (this) {
            case WATER -> POWER;
            case POWER -> JAM;
            case JAM -> BELT;
            case BELT -> WATER;
        }; }
        public int line() { return ordinal(); }
    }

    public enum Limit {
        LEARN, SECOND, THREE;
        public Limit next() { return switch (this) {
            case LEARN -> SECOND;
            case SECOND -> THREE;
            case THREE -> LEARN;
        }; }
    }

    public record Frame(int tick, int total, int pins, boolean stopped, boolean parked,
                        BeatWatch watch, FirstOut board, int answered) {
        public boolean count() { return (pins & COUNT) != 0; }
        public boolean alarm() { return (pins & FLAG) != 0; }
        public boolean source() { return (pins & INK) != 0; }
        public double deflection() {
            if (parked) return 0;
            if (watch.learning()) return watch.samples() / 3.0;
            return Math.min(1.0, (double) watch.elapsed(tick) / watch.limit());
        }
    }

    /// Answers are edits on a scrubbable strip. A reply made in the
    /// past replaces later replies. Two independent pins can call once each.
    public record Answers(int first, int second) {
        public static final Answers NONE = new Answers(-1, -1);

        public int code() { return (first + 1) | ((second + 1) << 12); }
        public static Answers decode(int code) {
            int a = (code & 4095) - 1, b = (code >>> 12) - 1;
            if (a < 0 || a >= TICKS) return NONE;
            return new Answers(a, b < a || b >= TICKS ? -1 : b);
        }
        public Answers at(int tick) {
            return first < 0 || first > tick ? new Answers(tick, -1) : new Answers(first, tick);
        }
    }

    public final Cause cause;
    public final Limit limit;
    public final boolean service;
    public final Answers answers;
    private final Frame[] strip = new Frame[TICKS];
    private int firstTrip = -1, firstGap = -1;

    public BellDrill(Cause cause, Limit limit, boolean service, Answers answers) {
        this.cause = cause;
        this.limit = limit;
        this.service = service;
        this.answers = service ? Answers.NONE : answers;
        var counter = new BatchCounter();
        counter.preset(1);
        BeatWatch watch = switch (limit) {
            case LEARN -> BeatWatch.FACTORY.learn();
            case SECOND -> BeatWatch.FACTORY.seconds(1);
            case THREE -> BeatWatch.FACTORY;
        };
        boolean pulse = false, late = false;
        FirstOut board = FirstOut.CLEAR;
        for (int t = 0; t < TICKS; t++) {
            boolean stopped = t >= CUT && t < CLEAR;
            boolean park = stopped && service;
            boolean old = pulse;
            // A delivery wakes the tally on the following tick. A continuous
            // high never winds the hand twice. The watch releases its output
            // at the scheduled edge just after a fresh arrival.
            pulse = counter.conducting(t);
            if (park) watch = watch.park();
            if (!park && pulse && !old) watch = watch.trip(t);
            boolean alarm = watch.missed(t) || late && pulse && !old;
            late = alarm;
            if (alarm && firstGap < 0) firstGap = t;
            if (!stopped && t % PERIOD == PERIOD / 2) counter.advance(t);
            boolean source = stopped && !park && cause != Cause.BELT;
            int levels = (source ? 1 << cause.line() : 0) | (alarm ? 1 << WATCH_LINE : 0);
            if (levels != 0 && firstTrip < 0) firstTrip = t;
            int stamps = (cause.stamp << (4 * cause.line())) | (FirstOut.MISSED << (4 * WATCH_LINE));
            board = board.sample(15, levels, stamps);
            int count = board.waiting();
            if (t == this.answers.first()) board = board.answer();
            if (t == this.answers.second()) board = board.answer();
            int pins = (source ? INK : 0) | (pulse ? COUNT : 0) | (alarm ? FLAG : 0);
            strip[t] = new Frame(t, (int) counter.total(), pins, stopped, park, watch, board, count - board.waiting());
        }
    }

    public int firstTrip() { return firstTrip; }
    public int firstGap() { return firstGap; }
    public Frame at(double phase) { return strip[Math.clamp((int) (phase * TICKS), 0, TICKS - 1)]; }
    public static double phase(int tick) { return (tick + .5) / TICKS; }
    public int pins(int tick) { return strip[tick].pins(); }
}
