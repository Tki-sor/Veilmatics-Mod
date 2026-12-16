package io.github.tki_sor.veilmatics.simulation;

/// One named port of a glass tee. Count only confirmed receipts through
/// this plane, never the total at the junction. There is no stored fluid
/// in the wheel and no fictitious flow between two adjacent receipts.
public final class VaneWindow {
    public static final int SECONDS = 4;
    public static final int LENGTH = SECONDS * Electrical.TICKS_PER_SECOND;
    public static final int COAST = Electrical.TICKS_PER_SECOND / 2;
    public static final int IN = 1, OUT = 2, BOTH = 3;
    public enum Trip {
        QUIET(0), SHORT(1), NORMAL(2), LONG(SECONDS), BACKFLOW(0);
        public final int delay;
        Trip(int seconds) { delay = seconds * Electrical.TICKS_PER_SECOND; }
        private static final Trip[] ALL = values();
        public Trip next() { return ALL[(ordinal() + 1) % ALL.length]; }
        public static Trip of(int index) { return index >= 0 && index < ALL.length ? ALL[index] : QUIET; }
    }

    public record Sample(int ticks, int direction, int grade, long incoming, long outgoing,
                         boolean hot, boolean primed, boolean reverse, long idle) {
        public static final Sample BLANK = new Sample(0, 0, 0, 0, 0, false, false, false, 0);

        public boolean ready() { return ticks == LENGTH && primed; }
        public long sum() { return incoming + outgoing; }
        public int strength() {
            // 1 B/s over the observed window reaches the final mark.
            return !ready() ? 0 : (int)Math.min(15, Math.ceilDiv(sum() * 15, SECONDS * ProcessWater.BUCKET_MB));
        }
        public boolean tripped(Trip setting) {
            if (!primed || setting == Trip.QUIET) return false;
            if (setting == Trip.BACKFLOW) return reverse && idle < COAST;
            return idle >= setting.delay;
        }
    }

    // History is a local, lazy mechanical memory, not save data. Exact
    // tick bins keep the half-second pump packet on the correct side of
    // a moving four-second boundary. A long idle interval ages in O(1).
    private int[] bins;
    private long through = Long.MIN_VALUE, start, last = Long.MIN_VALUE;
    private long incoming, outgoing;
    private int contact, grade;
    private boolean hot;

    public void clear() {
        bins = null;
        through = last = Long.MIN_VALUE;
        incoming = outgoing = 0;
        contact = grade = 0;
        hot = false;
    }

    private void advance(long now) {
        if (now < through) clear();
        if (through == Long.MIN_VALUE) start = now;
        else if (bins != null && now - through >= LENGTH) {
            bins = null;
            incoming = outgoing = 0;
        } else if (bins != null) {
            for (long tick = through; tick < now; ++tick) {
                int i = 2 * Math.floorMod(tick + 1, LENGTH);
                incoming -= bins[i];
                outgoing -= bins[i + 1];
                bins[i] = bins[i + 1] = 0;
            }
        }
        through = now;
    }

    public void note(long now, boolean outward, boolean molten, int mb) {
        if (mb <= 0) return;
        // Reusing one pipe for lava after dismantling its water feed
        // must never blend the fluids or retain a previous direction.
        if (last != Long.MIN_VALUE && hot != molten) clear();
        advance(now);
        if (now != last) contact = grade = 0;
        hot = molten;
        last = now;
        contact |= outward ? OUT : IN;
        if (bins == null) bins = new int[2 * LENGTH];
        int slot = 2 * Math.floorMod(now, LENGTH) + (outward ? 1 : 0);
        int accepted = Math.min(mb, Integer.MAX_VALUE - bins[slot]);
        bins[slot] += accepted;
        if (outward) outgoing += accepted;
        else incoming += accepted;
        grade = Math.max(grade, GlassDose.band(bins[slot]));
    }

    public Sample sample(long now) {
        advance(now);
        boolean armed = last != Long.MIN_VALUE;
        long idle = armed ? Math.max(0, now - last) : 0;
        int direction = !armed || idle >= COAST ? 0 : contact;
        return new Sample(Math.clamp(now - start, 0, LENGTH), direction, direction == 0 ? 0 : grade,
                incoming, outgoing, hot, armed, (contact & IN) != 0, idle);
    }
}
