package io.github.tki_sor.veilmatics.simulation;

import java.util.List;

/// Isolated bench. Keep exact field measurements on unedited beats. The punch
/// rail below the trace is always the unedited contact, not the trial pin.
public final class DemandTrial {
    private static final DemandTape MILL = new DemandTape(3, 0, 3,
            List.of(0, 2000, 8000, 2000, 2000, 4000, 6000, 6000, 8000, 6000,
                    4000, 4000, 2000, 2000, 0, 0, 2000, 2000, 0, 0));
    private static final DemandTape STORE = new DemandTape(2, 0, 2,
            List.of(4000, 4000, 4000, 3700, 3500, 3100, 3500, 2900, 2900, 3400,
                    3100, 2900, 2900, 2500, 2500, 2200, 2000, 3500, 3000, 0));

    // A single 32 kJ head falls under a 4 kW load. A low-reserve cut takes
    // two beats; the returning boiler then pays 2 kJ each half-second.
    private static final DemandTape OUTAGE = new DemandTape(3, 0, 3,
            List.of(26000, 24000, 22000, 20000, 18000, 16000, 14000, 14000, 14000, 16000,
                    18000, 20000, 22000, 24000, 26000, 28000, 30000, 30000, 28000, 26000),
            Electrical.ACCUMULATOR_J);

    private final DemandTape field;
    private final int[] sketch = new int[DemandTape.LIMIT];
    private DemandTape strip;
    private int pin, changes, working, original;
    private int leftBeat, leftW;

    public DemandTrial() { this(null); }

    public DemandTrial(DemandTape recorded) {
        if (recorded != null && !recorded.valid()) throw new IllegalArgumentException("Bad trace");
        field = recorded;
        strip = recorded == null ? MILL : recorded;
        reset();
    }

    public void next() {
        if (strip == MILL) strip = STORE;
        else if (strip == STORE) strip = field == null ? OUTAGE : field;
        else strip = MILL;
        reset();
    }

    public void reset() {
        changes = 0;
        for (int i=0; i<size(); ++i) sketch[i] = strip.reading(i);
        pin = strip.pin();
        original = run(true);
        working = run(false);
    }

    public void mark(int notch) {
        if (notch < 1 || notch > 4 || notch == pin) return;
        pin = notch;
        working = run(false);
    }

    public void begin(int beat, int watts) {
        leftBeat = Math.clamp(beat, 0, size()-1);
        leftW = Math.clamp(watts, 0, DemandWatch.MAX);
        draw(beat, watts);
    }

    /// Fill the beats crossed by each pointer event. The result is
    /// independent of the rate at which a UI can dispatch drag events.
    public void draw(int beat, int watts) {
        int end = Math.clamp(beat, 0, size()-1);
        int value = Math.clamp(watts, 0, DemandWatch.MAX);
        int steps = Math.abs(end - leftBeat);
        boolean dirty = false;
        for (int i=Math.min(1, steps); i<=steps; ++i) {
            int j = leftBeat + Integer.signum(end - leftBeat) * i;
            int w = steps == 0 ? value : leftW + (value - leftW)*i/steps;
            if (sketch[j] == w) continue;
            sketch[j] = w;
            if (w == strip.reading(j)) changes &= ~(1 << j);
            else changes |= 1 << j;
            dirty = true;
        }
        leftBeat = end;
        leftW = value;
        if (dirty) working = run(false);
    }

    private int run(boolean actual) {
        var watch = strip.start(actual ? strip.source() : pin);
        int bits = watch.shed() ? 1 : 0;
        for (int i=0; i<size(); i++) {
            if (actual || !changed(i)) strip.sample(watch, strip.loads().get(i));
            else if (reserve()) watch.sampleReserve(sketch[i], DemandWatch.MAX);
            else watch.sample(sketch[i]);
            if (watch.shed()) bits |= 2 << i;
        }
        return bits;
    }

    public int size() { return strip.loads().size(); }
    public int period() { return strip.durationTicks(); }
    public int mark() { return pin; }
    public int threshold() { return DemandWatch.threshold(pin, reserve()); }
    public int originalThreshold() { return DemandWatch.threshold(strip.source(), reserve()); }
    public boolean reserve() { return strip.reserve(); }
    public int goalJ() { return strip.goalJ(); }
    public int storedJ(int beat) { return strip.loads().get(beat); }
    public int demand(int beat) { return sketch[beat]; }
    public boolean changed(int beat) { return (changes & 1 << beat) != 0; }
    public boolean sketch() { return changes != 0; }
    public boolean onSite() { return strip == field; }
    public boolean charging() { return strip == STORE; }
    public boolean original(int beat) { return (original & (2 << beat)) != 0; }
    public int previous(int beat) { return strip.reading(beat); }
    public boolean output(int beat) { return (working & (2 << beat)) != 0; }
    public int beat(double phase) { return Math.clamp((int)(phase*size()), 0, size()-1); }
    public boolean tripped(double phase) {
        // The first sample is complete at +0.5 s, not at t = 0.
        return (working & (1 << Math.clamp((int)(phase*size() + 1e-6), 0, size()))) != 0;
    }
}
