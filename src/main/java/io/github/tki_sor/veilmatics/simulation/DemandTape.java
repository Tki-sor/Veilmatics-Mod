package io.github.tki_sor.veilmatics.simulation;

import java.util.ArrayList;
import java.util.List;

/// A punched demand strip. A movable red pin selects a rehearsal; it does
/// not change the recorded setting, contact memory, or measured ordinates.
/// A zero goal is the original cable format (watts). For a storage trace keep
/// real joules, not rounded percentages: one joule may decide a relay contact.
public record DemandTape(int source, int entry, int pin, List<Integer> loads, int goalJ) {
    public static final int LIMIT = 20;
    public static final int PERIOD = PowerWindow.TICKS;

    // A freeform station may have hundreds of cupboards. The compact tape format
    // already reserves three low bits for its switch, not for a fixed 17-cabinet layout.
    public static final int MAX_J = Integer.MAX_VALUE >>> 3;

    public DemandTape(int source, int entry, int pin, List<Integer> loads) {
        this(source, entry, pin, loads, 0);
    }

    public DemandTape {
        loads = List.copyOf(loads);
    }

    public boolean valid() {
        if (source < 1 || source > 4 || entry < 0 || entry > 7 || pin < 1 || pin > 4
                || loads.isEmpty() || loads.size() > LIMIT) return false;
        if (goalJ < 0 || goalJ > MAX_J || goalJ % Electrical.STORAGE_STEP_J != 0) return false;
        for (int sample : loads) if (sample < 0 || sample > (reserve() ? MAX_J : DemandWatch.MAX)) return false;
        return true;
    }

    public boolean reserve() { return goalJ > 0; }

    public int reading(int index) {
        int raw = loads.get(index);
        return reserve() ? (int) ((long) Math.min(raw, goalJ) * DemandWatch.MAX / goalJ) : raw;
    }

    public void sample(DemandWatch watch, int raw) {
        if (reserve()) watch.sampleReserve(raw, goalJ);
        else watch.sample(raw);
    }

    public DemandTape turn() {
        return new DemandTape(source, entry, pin % 4 + 1, loads, goalJ);
    }

    public DemandWatch start(int setting) {
        var dial = new DemandWatch();
        dial.startStrip(source, entry, reserve());
        dial.setNotch(setting);
        return dial;
    }

    public DemandWatch replay() {
        var dial = start(pin);
        for (int raw : loads) sample(dial, raw);
        return dial;
    }

    public int durationTicks() { return loads.size() * PERIOD; }

    /// One tiny ring per mounted recorder on the server, no history
    /// broadcast and no writes on a steady load. A conductor removed, a
    /// chunk gone cold or a changed setting breaks the paper.
    public static final class Spool {
        private final int[] marks = new int[LIMIT];
        private int head, count, source, goalJ;
        private long end;

        public void clear() { count = head = 0; }

        public void take(long now, DemandWatch watch, int watts) {
            take(now, watch, watts, 0);
        }

        public void take(long now, DemandWatch watch, int sample, int targetJ) {
            if (sample < 0 || targetJ < 0) {
                clear();
                return;
            }
            if (now != end + PERIOD || source != watch.notch() || goalJ != targetJ) clear();
            goalJ = targetJ;
            source = watch.notch();
            end = now;
            int entry = watch.reserve() == (targetJ > 0) ? watch.ratchet() : 0;
            marks[head] = Math.min(targetJ == 0 ? DemandWatch.MAX : MAX_J, sample) << 3 | entry;
            head = (head + 1) % LIMIT;
            count = Math.min(count + 1, LIMIT);
        }

        public boolean available(long now) {
            return count > 0 && now >= end && now - end <= PERIOD;
        }

        public DemandTape cut() {
            if (count == 0) throw new IllegalStateException("No meter trace");
            int start = (head - count + LIMIT) % LIMIT;
            var loads = new ArrayList<Integer>(count);
            for (int i = 0; i < count; i++)
                loads.add(marks[(start + i) % LIMIT] >>> 3);
            return new DemandTape(source, marks[start] & 7, source, loads, goalJ);
        }
    }
}
