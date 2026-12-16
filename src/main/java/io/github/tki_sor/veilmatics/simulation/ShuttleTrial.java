package io.github.tki_sor.veilmatics.simulation;

/// One reversible JEI trial. Nothing is inserted into the world: the packet, meter,
/// and cam are the production rules. The pilot is sampled only after its neighbour's
/// transition. A fast pump can fire two beats between strokes, not two split deliveries.
public final class ShuttleTrial {
    public static final int HOME = 4 * ProcessWater.BUCKET_MB;
    public static final int STOCK = ProcessWater.RESERVE_MB - HOME;
    private static final int RELEASE = 20;

    public record Sample(int tick, int firstMb, int secondMb, int remainder, int step, int beats,
                         boolean contact, boolean pilot, boolean shifted) {
        public int totalMb() { return firstMb + secondMb; }
        public int stockMb() { return ProcessWater.RESERVE_MB - totalMb(); }
        public int workJ() { return RelayGear.J_PER_MB * totalMb(); }
    }

    private final RelayGear gear;
    private final DoseRegister.Scale dose;
    private final CamScore score;
    private final boolean reversed;
    private final Sample[] trace;
    private final int stop;

    public ShuttleTrial(RelayGear gear, DoseRegister.Scale dose, int pegs, boolean reversed) {
        this.gear = gear;
        this.dose = dose;
        this.score = new CamScore((CamScore.SHUTTLE.word() & ~255) | (pegs & 255)).complement();
        this.reversed = reversed;
        stop = Math.ceilDiv(STOCK, gear.packetMb) * RelayGear.TICKS;
        trace = new Sample[stop + RELEASE + 1];

        DoseRegister counter = new DoseRegister();
        counter.select(dose);
        int a = 0, b = 0, step = -1, beats = 0;
        int nextEdge = 0, crank = -1;
        boolean contact = false, pilot = false;
        for (int tick = 0; tick < trace.length; tick++) {
            boolean shifted = pilot;
            if (tick == crank) {
                step = score.advance(step);
                pilot = (score.drive(step, 0) & CamScore.LEFT) != 0;
                beats++;
            }
            if (tick >= nextEdge && (contact || counter.pending() > 0)) {
                contact = !contact && counter.takeBeat();
                nextEdge = tick + DoseRegister.HOLD_TICKS;
                if (contact) crank = tick + 1;
            }
            if (tick > 0 && tick <= stop && tick % RelayGear.TICKS == 0) {
                int pass = gear.demandMb(ProcessWater.RESERVE_MB, STOCK - a - b);
                if (shifted == reversed) a += pass;
                else b += pass;
                counter.deliver(false, pass);
            }
            trace[tick] = new Sample(tick, a, b, counter.remainder(), step, beats, contact, pilot, shifted);
        }
    }

    public RelayGear gear() { return gear; }
    public DoseRegister.Scale dose() { return dose; }
    public int pegs() { return score.word() & 255; }
    public boolean reversed() { return reversed; }
    public int stop() { return stop; }
    public int ticks() { return trace.length - 1; }
    public Sample tick(int n) { return trace[Math.clamp(n, 0, ticks())]; }
    public Sample at(double phase) { return tick((int) (phase * ticks())); }
    public double phase(int tick) { return Math.clamp((tick + .125) / ticks(), 0, 1); }

    /// Inspection is circular. When unmetered (e.g. one 16 B step in 12 B) jump to
    /// the end instead of pretending the valve received a pilot.
    public int nextEdge(int now) {
        for (int i = 1; i <= ticks(); i++) {
            int j = (now + i - 1) % ticks() + 1;
            if (trace[j].shifted() != trace[j - 1].shifted()) return j;
        }
        return stop;
    }
}
