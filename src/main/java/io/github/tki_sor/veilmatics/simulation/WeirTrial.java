package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.HeadDrop.TICKS;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.CAPACITY_MB;

/// A two-course header over one weir, with one idle cell per outlet.
/// No running costs, pumps, new stock or hidden withdrawals in this trial.
/// Every column in the chart is one committed half-second, not a rate.
public final class WeirTrial {
    public static final int PERIOD = 20 * TICKS;
    public static final int DEFAULT_MB = 375;
    public static final int FLAT = 8;
    public static final int HILL = FLAT - 3 * 16;
    public static final int START = TowerHead.capacity(2);

    public record Setup(int mark, int initial, boolean raised) {
        public Setup {
            mark = Math.clamp(mark, 0, WeirBalance.LAST);
            initial = Math.clamp(initial, 0, CAPACITY_MB);
        }
        public int target() { return WeirBalance.setting(mark); }
        public int crest() { return raised ? HILL : FLAT; }
    }

    public record Point(int source, int blue, int amber, int primary, int overflow, boolean cut) {
        public int spent() { return START - source; }
        public boolean full() { return blue == CAPACITY_MB && amber == CAPACITY_MB; }
    }

    private final Setup settings;
    private final Point[] history = new Point[PERIOD / TICKS + 1];
    private final Point alternative;

    public WeirTrial(Setup seed) {
        settings = seed;
        simulate(seed);
        alternative = simulate(new Setup(seed.mark,seed.initial,!seed.raised));
    }

    public Setup settings() { return settings; }
    public Point comparison() { return alternative; }
    public Point at(int tick) { return history[Math.clamp(tick,0,PERIOD)/TICKS]; }
    public static int tick(double phase) { return Math.clamp(Math.round(phase * PERIOD),0,PERIOD); }

    private Point simulate(Setup seed) {
        int stock = START, blue = seed.initial, amber = 0;
        Point now = new Point(stock, blue, amber, 0, 0, false);
        boolean remember = seed == settings;
        if (remember) history[0] = now;
        for (int step = 1; step < history.length; step++) {
            var split = WeirBalance.split(stock,stock,
                    new WeirBalance.Outlet(CAPACITY_MB-blue,FLAT),
                    new WeirBalance.Outlet(CAPACITY_MB-amber,seed.crest()),
                    WeirBalance.shortfall(CAPACITY_MB,blue,seed.target()));
            stock -= split.total();
            blue += split.main();
            amber += split.spill();
            boolean cut = amber < CAPACITY_MB && HeadDrop.steps(stock,seed.crest()) == 0;
            now = new Point(stock,blue,amber,split.main(),split.spill(),cut);
            if (remember) history[step] = now;
        }
        return now;
    }
}
