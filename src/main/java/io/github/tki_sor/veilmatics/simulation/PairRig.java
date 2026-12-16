package io.github.tki_sor.veilmatics.simulation;

/// Eight-second workshop exercise: an already-fed pump and a regular belt
/// supplied through a chute. A meter may finish paying out the previous
/// stroke after its brake closes; it is never reset when a kit is struck.
public final class PairRig {
    public static final int TICKS = 8 * Electrical.TICKS_PER_SECOND;
    public static final int BEAT = 2 * BeltTransfer.STANDARD_TICKS;
    public static final int OFF = TICKS / 4, ON = TICKS * 5 / 8;
    public static final int WET = 1, PARTS = 2, PARK = 4;
    public record Frame(int tick, PairLedger stock, int water, int parts, int waiting, int stopped, int brakes,
                        boolean left, boolean right, boolean striker, int lastStrike) {
        public boolean held(int side) { return ((stopped | brakes) & side) != 0; }
        public int pins() {
            return (left ? 15 : 0) | (right ? 240 : 0) | (striker ? 3840 : 0) | (5 * brakes << 12);
        }
    }

    private final Frame[] frames = new Frame[TICKS];
    private final TraceRoll tape;

    public PairRig(int water, int items, boolean boost, int interruption) {
        PairLedger ledger = PairLedger.EMPTY.set(true, water).set(false, items);
        DoseRegister meter = new DoseRegister();
        BatchCounter counter = new BatchCounter();
        meter.select(DoseRegister.Scale.QUARTER);
        counter.preset(1);
        RelayGear gear = boost ? RelayGear.BOOST : RelayGear.LINE;
        int earliest = 0, phase = 0, last = -TICKS;
        boolean over = false, signal = false;
        var writer = new TraceRoll.Writer(0, 0);
        for (int t = 0; t < TICKS; t++) {
            // The contact bank presents the previous receipt at the beginning
            // of the next tick. Settle the striker before new edges arrive.
            phase = ledger.step(phase);
            if (phase == 2 * PairLedger.BEAT) {
                ledger = ledger.strike();
                last = t;
            }
            int pause = t >= OFF && t < ON ? interruption : 0;
            int brakes = (pause & PARK) != 0 ? 3 : (ledger.brakeA() ? WET : 0) | (ledger.brakeB() ? PARTS : 0);
            boolean high = counter.conducting(t);
            boolean prior = over;
            if (t >= earliest && (over || meter.pending() > 0)) {
                over = !over && meter.takeBeat();
                earliest = t + DoseRegister.HOLD_TICKS;
            }
            ledger = ledger.accept(over && !prior, high && !signal);
            signal = high;
            if (t != 0 && t % RelayGear.TICKS == 0 && ((pause | brakes) & WET) == 0)
                meter.deliver(false, gear.packetMb);
            if (t != 0 && t % BEAT == 0 && ((pause | brakes) & PARTS) == 0) counter.advance(t);
            var frame = new Frame(t, ledger, (int) meter.volume(false), (int) counter.total(),
                    (int) meter.pending(), pause, brakes, over, high, phase > PairLedger.BEAT, last);
            frames[t] = frame;
            writer.sample(t, frame.pins());
        }
        tape = writer.tear(TICKS, TraceRoll.End.SAMPLE);
    }

    public Frame tick(int index) { return frames[Math.clamp(index, 0, TICKS - 1)]; }
    public Frame at(double fraction) { return tick((int)(fraction * TICKS)); }
    public TraceRoll strip() { return tape; }
}
