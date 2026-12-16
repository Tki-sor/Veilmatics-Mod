package io.github.tki_sor.veilmatics.simulation;

import java.util.Arrays;

/// Put the two contacts of a real cam drawing on an interlock. The drum
/// gets its steps from the same eight opportunities as the conveyor or
/// water exercise. No fabricated extra parts arrive to finish a held proof.
public final class WitnessTrial {
    public static final int WATER = 1, COARSE = 2;
    private static final int RELEASE = 4, ALARM = 8;
    public record Moment(int tick, int step, int pins, Witness latch, int passed) {
        public int marks() {
            return pins | (latch.passing() ? RELEASE : 0) | (latch.tripped() ? ALARM : 0);
        }
    }

    private final Moment[] reel;
    public final CamScore score;
    public final Witness dial;
    public final int feed, fault, ticks;
    public final boolean shut;

    public WitnessTrial(CamScore score, Witness setting, int feed, boolean shut) {
        this.score = score;
        this.dial = setting.clear();
        this.feed = feed;
        this.shut = shut;
        var drive = new InterlockTrace(score, (feed & WATER) != 0, (feed & COARSE) != 0, shut);
        // Keep drawing after the last index until the contact opens or
        // times out. A steady AND or seal-in does not need a long tail.
        int end = InterlockTrace.TICKS;
        var moments = new Moment[end + dial.window() + 2 * Witness.PULSE + 2 * Witness.STEP];
        int contacts = 0, edges = 0, releases = 0, alarm = -1, total = 0;
        Witness latch = dial;
        for (int t = 0; t < moments.length; t++) {
            // Same edge discipline as the block: the entire previous
            // game tick has settled before either output is driven.
            var prior = latch;
            latch = latch.tick(contacts, edges, true);
            if (latch.passing() && !prior.passing()) releases++;
            if (alarm < 0 && latch.tripped()) alarm = t;
            var sample = drive.tick(Math.min(t, end - 1));
            int next = t < end ? sample.pins() & 3 : score.drive(sample.step(), t - sample.strike());
            edges = next & ~contacts;
            contacts = next;
            moments[t] = new Moment(t, sample.step(), contacts, latch, releases);
            total = t + 1;
            if (t >= end && !latch.moving() && edges == 0 && prior.equals(latch)
                    && (alarm < 0 || t - alarm >= Witness.STEP)) break;
        }
        ticks = total;
        reel = Arrays.copyOf(moments, total);
        fault = alarm;
    }

    public Moment at(int tick) { return reel[Math.clamp(tick, 0, ticks - 1)]; }
    public Moment at(double phase) { return at((int) (phase * ticks)); }
    public Moment end() { return reel[ticks - 1]; }

    public int nextTripOrRelease(double phase) {
        if (fault >= 0) return fault;
        int start = at(phase).tick();
        for (int offset = 1; offset <= ticks; offset++) {
            int t = (start + offset) % ticks;
            if (t > 0 && reel[t - 1].passed() != reel[t].passed()) return t;
        }
        return ticks - 1;
    }
}
