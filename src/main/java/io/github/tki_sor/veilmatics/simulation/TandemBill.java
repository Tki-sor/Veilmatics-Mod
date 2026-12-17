package io.github.tki_sor.veilmatics.simulation;

/// One detector, two independent tickets. Full strokes overlap in time.
/// The lead head pays for the launch (once), neither for a skipped train.
public record TandemBill(boolean loading, int copper, int iron, int stop) {
    public static final TandemBill DEFAULT = new TandemBill(false, 4, 32, 2);
    public static final int APPROACH = 29;
    public int floor() { return RailBill.reserve(stop); }
    public int copperOnCart() { return loading ? 0 : 24; }
    public int pieces(boolean second) {
        return second ? RailBill.allowance(16, floor(), 0, iron)
                : RailBill.allowance(loading ? 16 : 0, floor(), copperOnCart(), copper);
    }
    public int strokes(boolean second) { return Math.ceilDiv(pieces(second), 8); }
    public int lifts() { return strokes(false) + strokes(true); }
    public int joules() { return lifts() == 0 ? 0 : (lifts() + 1) * RailBill.JOULES; }
    public int dwell() {
        return lifts() == 0 ? 0 : 1 + Math.max(strokes(false), strokes(true)) * RailBill.PERIOD;
    }
    public int period() { return APPROACH + dwell() + 31; }

    private int carried(boolean second, double time, boolean drop) {
        if (time < 1) return 0;
        double elapsed = (time - 1) / RailBill.PERIOD;
        int whole = (int)elapsed;
        boolean load = second || loading;
        int reaches = whole;
        if (load && !drop || load == drop && elapsed-whole >= .62) reaches++;
        return Math.min(pieces(second), reaches * 8);
    }
    public int settled(boolean second, double time) { return carried(second, time, true); }
    public int inGrip(boolean second, double time) {
        return carried(second, time, false) - settled(second, time);
    }
    public int depot(boolean second, double time) {
        int stock = second ? iron : copper;
        return stock + (second || loading ? -carried(second, time, false) : settled(second, time));
    }
    public int aboard(boolean second, double time) {
        return (second ? 0 : copperOnCart()) +
                (second || loading ? settled(second, time) : -carried(second, time, false));
    }
    public boolean moving(boolean second, double time) {
        return time >= 1 && time < 1 + strokes(second) * RailBill.PERIOD;
    }
    public float reach(double time) {
        double progress = (time - 1) % RailBill.PERIOD / RailBill.PERIOD;
        float u = (float) Math.clamp(progress < .62 ? progress / .62 : (1 - progress) / .38, 0, 1);
        return u * u * (3 - 2 * u);
    }
    public boolean held(boolean second, double time) { return inGrip(second, time) != 0; }
}
