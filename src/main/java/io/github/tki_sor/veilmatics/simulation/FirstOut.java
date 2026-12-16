package io.github.tki_sor.veilmatics.simulation;

/// A set of four drop shutters. A momentary pulse leaves its shutter out
/// until the operator answers. Answering a still-live line silences it until
/// it falls and rises again. Later arrivals cannot dislodge the first call.
public record FirstOut(int levels, int queue, int stamps) {
    public static final int LINES = 4;
    /// Four-bit contact marks shared by the physical annunciator and its training strip.
    public static final int MISSED = 6, DRY = 8, DRIVE = 11, JAM = 13;
    public static final int DARK = 0, WAIT = 1, LEAD = 2, SEEN = 3;
    public static final FirstOut CLEAR = new FirstOut(0, 0, 0);

    public FirstOut {
        if ((levels & ~15) != 0 || (stamps & ~0xffff) != 0 || !ordered(queue)) {
            throw new IllegalArgumentException("Malformed shutter register");
        }
    }

    private static boolean ordered(int word) {
        int used = 0;
        while (word != 0) {
            int pin = word & 7;
            if (pin < 1 || pin > LINES || (used & (1 << pin)) != 0) return false;
            used |= 1 << pin;
            word >>>= 3;
        }
        return true;
    }

    public static FirstOut restore(int levels, int queue, int stamps) {
        return new FirstOut(levels & 15, ordered(queue) ? queue : 0, stamps & 0xffff);
    }

    /// Comparator and operator-facing line numbers are 1..4; internal offsets
    /// are zero based, clockwise from north. Comparator 0 means no answer due.
    public int call() { return queue & 7; }
    public int waiting() { return (32 - Integer.numberOfLeadingZeros(queue) + 2) / 3; }

    public boolean live(int line) { return (levels & (1 << line)) != 0; }
    public int stamp(int line) { return (stamps >>> (4 * line)) & 15; }

    public int shutter(int line) {
        if (call() == line + 1) return LEAD;
        for (int q = queue >>> 3; q != 0; q >>>= 3) if ((q & 7) == line + 1) return WAIT;
        return live(line) ? SEEN : DARK;
    }

    /// Do not manufacture a falling edge on the unloaded side of a chunk
    /// boundary. Direct semaphore contacts stamp the reason at the rising
    /// edge. Dust and other switches have no code, only a line number.
    public FirstOut sample(int visible, int high, int labels) {
        int next = (levels & ~visible) | (visible & high & 15);
        if (next == levels) return this;
        int word = queue, tags = stamps, tail = 3 * waiting();
        for (int i = 0; i < LINES; i++) {
            if (((next ^ levels) & (1 << i)) == 0) continue;
            int known = shutter(i);
            if (known == WAIT || known == LEAD) continue;
            int mask = 15 << (4 * i);
            tags &= ~mask;
            if ((next & (1 << i)) == 0) continue;
            tags |= labels & mask;
            word |= (i + 1) << tail;
            tail += 3;
        }
        return new FirstOut(next, word, tags);
    }

    public FirstOut answer() {
        if (queue == 0) return this;
        int line = call() - 1;
        int tags = live(line) ? stamps : stamps & ~(15 << (line * 4));
        return new FirstOut(levels, queue >>> 3, tags);
    }
}
