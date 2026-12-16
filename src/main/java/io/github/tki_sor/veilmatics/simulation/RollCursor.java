package io.github.tki_sor.veilmatics.simulation;

/// Two independent verniers on the same piece of paper. A cursor carries
/// both the time and an index, so a short pulse which falls within one tick
/// can still be inspected with the brass step keys.
public final class RollCursor {
    private final TraceRoll tape;
    private final int duration;
    private int zero, span, time, reference, point;
    private int channel;

    public RollCursor(TraceRoll tape) {
        this.tape = tape;
        duration = Math.max(1, tape.ticks());
        span = duration;
        if (tape.changes() > 0) {
            time = tape.time(1);
            point = 1;
            while (channel < TraceRoll.CHANNELS - 1 && !tape.moved(point, channel)) channel++;
        }
    }

    public int duration() { return duration; }
    public int zero() { return zero; }
    public int span() { return span; }
    public int end() { return zero + span; }
    public int time() { return time; }
    public int reference() { return reference; }
    public int point() { return point; }
    public int channel() { return channel; }
    public boolean visible(int t) { return t >= zero && t <= end(); }

    public void channel(int lane) { channel = Math.clamp(lane, 0, TraceRoll.CHANNELS - 1); }
    public void mark(int tick) { reference = Math.clamp(tick, 0, tape.ticks()); }
    public void select(int tick) {
        time = Math.clamp(tick, 0, tape.ticks());
        point = tape.indexAt(time);
    }

    public void edge(boolean next) {
        if (next) {
            if (point == tape.changes()) select(tape.ticks());
            else time = tape.time(++point);
        } else {
            if (tape.time(point) < time) time = tape.time(point);
            else if (point > 0) time = tape.time(--point);
            else time = 0;
        }
        if (point > 0 && !tape.moved(point, channel)) {
            for (int i = 0; i < TraceRoll.CHANNELS; i++) {
                if (tape.moved(point, i)) {
                    channel = i;
                    break;
                }
            }
        }
        if (!visible(time)) centre(time);
    }

    public void centre(int tick) { zero = Math.clamp(tick - span / 2, 0, duration - span); }

    public void zoom(boolean closer, int anchor) {
        int next = closer ? Math.max(Math.min(8, duration), (span + 1) / 2) : Math.min(duration, span * 2);
        if (next == span) return;
        int pin = Math.clamp(anchor, zero, end());
        zero = Math.clamp(pin - Math.round((float) (pin - zero) * next / span), 0, duration - next);
        span = next;
    }

    /// Horizontal rulers: give adjacent labels enough room at any zoom.
    public int division() {
        for (int block = 1; block < 1000; block *= 10) {
            if (span <= 4 * block) return block;
            if (span <= 8 * block) return 2 * block;
            if (span <= 20 * block) return 5 * block;
        }
        return 1000;
    }
}
