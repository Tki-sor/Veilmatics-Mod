package io.github.tki_sor.veilmatics.simulation;

import java.util.ArrayList;
import java.util.List;

/// A punched demand strip. A movable red pin selects a rehearsal; it does
/// not change the recorded setting, contact memory, or measured ordinates.
public record DemandTape(int source, int entry, int pin, List<Integer> loads) {
    public static final int LIMIT = 20;
    public static final int PERIOD = PowerWindow.TICKS;

    public DemandTape {
        loads = List.copyOf(loads);
    }

    public boolean valid() {
        if (source < 1 || source > 4 || entry < 0 || entry > 7 || pin < 1 || pin > 4
                || loads.isEmpty() || loads.size() > LIMIT) return false;
        for (int sample : loads) if (sample < 0 || sample > DemandWatch.MAX) return false;
        return true;
    }

    public DemandTape turn() {
        return new DemandTape(source, entry, pin % 4 + 1, loads);
    }

    public DemandWatch start(int setting) {
        var dial = new DemandWatch();
        dial.startStrip(source, entry);
        dial.setNotch(setting);
        return dial;
    }

    public DemandWatch replay() {
        var dial = start(pin);
        for (int watts : loads) dial.sample(watts);
        return dial;
    }

    public int durationTicks() { return loads.size() * PERIOD; }

    /// One tiny ring per mounted recorder on the server, no history
    /// broadcast and no writes on a steady load. A conductor removed, a
    /// chunk gone cold or a changed setting breaks the paper.
    public static final class Spool {
        private final short[] marks = new short[LIMIT];
        private int head, count, source;
        private long end;

        public void clear() { count = head = 0; }

        public void take(long now, DemandWatch watch, int watts) {
            if (watts < 0) {
                clear();
                return;
            }
            if (now != end + PERIOD || source != watch.notch()) clear();
            source = watch.notch();
            end = now;
            marks[head] = (short) (Math.min(DemandWatch.MAX, watts) << 3 | watch.ratchet());
            head = (head + 1) % LIMIT;
            count = Math.min(count + 1, LIMIT);
        }

        public boolean available(long now) {
            return count > 0 && now >= end && now - end <= PERIOD;
        }

        public DemandTape cut() {
            if (count == 0) throw new IllegalStateException("No cable trace");
            int start = (head - count + LIMIT) % LIMIT;
            var loads = new ArrayList<Integer>(count);
            for (int i = 0; i < count; i++)
                loads.add(Short.toUnsignedInt(marks[(start + i) % LIMIT]) >>> 3);
            return new DemandTape(source, marks[start] & 7, source, loads);
        }
    }
}
