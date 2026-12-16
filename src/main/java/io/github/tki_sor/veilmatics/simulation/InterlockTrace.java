package io.github.tki_sor.veilmatics.simulation;

/// A short shop-floor exercise, replayable in either direction. Each frame is the
/// settled state at an integer tick. This is not a recipe, an estimate of pipe
/// throughput, or an observation of the player's actual machines.
public final class InterlockTrace {
    public static final int INTERVAL = 2 * BeltTransfer.STANDARD_TICKS;
    public static final int TICKS = 8 * INTERVAL + INTERVAL / 2;
    public static final int CLOSED = 2 * INTERVAL + INTERVAL / 2;
    public static final int OPEN = CLOSED + 2 * INTERVAL;
    public static final int CLOCK = 4;

    public record Sample(int tick, int total, int tooth, int waiting, int step, int strike,
                         int pins, boolean delivered, boolean blocked) {
        public boolean clock() { return (pins & CLOCK) != 0; }
        public boolean lit(int track) { return (pins & track) == 0; }
        public boolean moving() { return strike >= 0 && tick - strike < 3; }
    }

    public final CamScore score;
    public final boolean fluid, coarse, cut;
    private final Sample[] strip = new Sample[TICKS];

    public InterlockTrace(CamScore score, boolean fluid, boolean coarse, boolean cut) {
        this.score = score;
        this.fluid = fluid;
        this.coarse = coarse;
        this.cut = cut;
        var meter = new DoseRegister();
        meter.select(coarse ? DoseRegister.Scale.BUCKET : DoseRegister.Scale.QUARTER);
        var counter = new BatchCounter();
        counter.preset(coarse ? 2 : 1);
        boolean high = false, advance = false;
        int earliest = 0, index = -1, strike = -1;
        for (int t = 0; t < TICKS; t++) {
            // Rising edge -> one scheduled step, never another step while held.
            if (advance) {
                index = score.advance(index);
                strike = t;
            }
            boolean old = high;
            if (!fluid) high = counter.conducting(t);
            else if (t >= earliest && (high || meter.pending() > 0)) {
                high = !high && meter.takeBeat();
                earliest = t + DoseRegister.HOLD_TICKS;
            }
            advance = high && !old;

            // The transport callback only records a successful handoff. In particular
            // a shutter that is down for two cycles cannot mint spurious counts.
            boolean blocked = cut && t >= CLOSED && t < OPEN;
            boolean delivered = !blocked && t % INTERVAL == 0 && t > 0
                    && (!fluid || t % (2 * INTERVAL) == INTERVAL);
            if (delivered) {
                if (fluid) meter.deliver(false, DoseRegister.Scale.BUCKET.millibuckets);
                else counter.advance(t);
            }
            int pins = score.drive(index, t - strike) | (high ? CLOCK : 0);
            strip[t] = new Sample(t, fluid ? (int) meter.volume(false) : (int) counter.total(),
                    fluid ? meter.remainder() : counter.tooth(), (int) meter.pending(),
                    index, strike, pins, delivered, blocked);
        }
    }

    public Sample at(double phase) {
        return strip[Math.clamp((int) (phase * TICKS), 0, TICKS - 1)];
    }

    public Sample tick(int tick) { return strip[tick]; }
}
