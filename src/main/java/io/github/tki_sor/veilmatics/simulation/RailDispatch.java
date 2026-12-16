package io.github.tki_sor.veilmatics.simulation;

/// Rehearse one chest wagon between two rail buffers. Racks start stocked
/// and empty, respectively. The coast is a measured input, never inferred
/// from track length: vanilla slopes, brakes and boosts own that interval.
public record RailDispatch(int dial, int slots, int cruiseTicks, boolean cases) {
    public static final int WAGON = 27;
    public RailDispatch {
        if (dial <= 0 || RailBill.clamp(dial) != dial || slots < 1 || slots > 54
                || cruiseTicks < 10 || cruiseTicks > 240 || cruiseTicks % RailBill.PERIOD != 0)
            throw new IllegalArgumentException("Invalid rail workshop");
    }
    public enum Stage { LOADING, DISPATCH, OUTBOUND, UNLOADING, RELEASE, RETURN, HOME, OVERBILL, NO_ROOM }
    public record Stop(Stage stage, int onBoard, int delivered, int joules, double travel, double arm) {}

    public int order() { return RailBill.target(dial); }
    private int space(int count) { return (cases ? 1 : 64) * count; }
    public int sent() { return Math.min(order(), space(WAGON)); }
    public boolean departs() { return sent() == order(); }
    public int delivered() { return departs() ? Math.min(order(), space(slots)) : 0; }
    public boolean returns() { return delivered() == order(); }
    public int grip() { return RailBill.stroke(space(1), space(1), order()); }
    private int outbound() { return Math.ceilDiv(sent(), grip()); }
    private int inbound() { return Math.ceilDiv(delivered(), grip()); }
    public int strokes() { return outbound() + inbound() + (departs() ? 1 : 0) + (returns() ? 1 : 0); }
    public int joules() { return RailBill.JOULES * strokes(); }
    public int workTicks() { return strokes() * RailBill.PERIOD; }
    public int elapsed() { return workTicks() + cruiseTicks * ((departs() ? 1 : 0) + (returns() ? 1 : 0)); }
    public int cycle() { return elapsed() + (returns() ? 12 : 50); } // Read-back at rest is not billed.

    public Stop sample(double phase) {
        double tick = Math.clamp(phase, 0, 1) * cycle();
        int cost = RailBill.JOULES, period = RailBill.PERIOD;
        int n = (int) tick / period;
        if (n < outbound())
            return new Stop(Stage.LOADING, n * grip(), 0, cost * n, 0, tick / period - n);
        if (!departs()) return new Stop(Stage.OVERBILL, sent(), 0, joules(), 0, 0);
        tick -= period * outbound();
        if (tick < period) return new Stop(Stage.DISPATCH, sent(), 0, cost * outbound(), 0, 0);
        tick -= period;
        int billed = outbound() + 1;
        if (tick < cruiseTicks)
            return new Stop(Stage.OUTBOUND, sent(), 0, cost * billed, tick / cruiseTicks, 0);
        tick -= cruiseTicks;
        n = (int) tick / period;
        if (n < inbound())
            return new Stop(Stage.UNLOADING, sent() - n * grip(), n * grip(),
                    cost * (billed + n), 1, tick / period - n);
        if (!returns()) return new Stop(Stage.NO_ROOM, sent() - delivered(), delivered(), joules(), 1, 0);
        tick -= period * inbound();
        if (tick < period) return new Stop(Stage.RELEASE, 0, delivered(), joules() - cost, 1, 0);
        tick -= period;
        if (tick < cruiseTicks) return new Stop(Stage.RETURN, 0, delivered(), joules(), 1 - tick / cruiseTicks, 0);
        return new Stop(Stage.HOME, 0, delivered(), joules(), 0, 0);
    }
}
