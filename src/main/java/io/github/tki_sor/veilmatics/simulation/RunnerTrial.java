package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.HeadDrop.*;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.*;

/// A demonstration of real recovery, with a primed inlet line, two empty
/// working chambers and no other source. The near cell has two batches of
/// feedstock. It is disconnected in bypass mode. No replica of the real
/// tank is drained by a seek or a change of settings.
public final class RunnerTrial {
    public static final int PERIOD = 20 * TICKS;
    public static final int DISH_COUNT = 2;
    public static final int ORDERS = 2;
    public static final int BASE_DELTA = 8;

    public record Setup(int sourceMb, int protectedMb, int delta16, boolean unplugged) {
        public Setup {
            sourceMb = Math.clamp(sourceMb, 0, TowerHead.MAX_MB);
            protectedMb = Math.clamp(protectedMb, 0, RESERVE_MB);
            delta16 = Math.clamp(delta16, -2_048, BASE_DELTA + 16 * MAX_PENSTOCK);
        }
    }

    public record Point(int leftMb, int filledMb, int totalMb, int suppliedJ, int plates,
                        int heldUnits, int spilledUnits, int movedMb, int headSteps) {
        public int storeJ() { return heldUnits / MAX_STEPS; }
        public int stationJ() { return suppliedJ - plates * Electrical.ELECTROLYSIS_J; }
    }

    private final Setup settings;
    private final Point[] frames = new Point[PERIOD / TICKS + 1];
    private final Point comparison;

    public RunnerTrial(Setup settings) {
        this.settings = settings;
        simulate(settings, frames);
        comparison = simulate(new Setup(settings.sourceMb, settings.protectedMb,
                settings.delta16, !settings.unplugged), new Point[frames.length]);
    }

    public Setup settings() { return settings; }
    public Point comparison() { return comparison; }
    public Point at(int ticks) { return frames[Math.clamp(ticks, 0, PERIOD) / TICKS]; }
    public static int tick(double phase) { return Math.clamp(Math.round(phase * PERIOD), 0, PERIOD); }

    private static Point simulate(Setup setup, Point[] history) {
        int stock = setup.sourceMb, water = 0, held = 0, spent = 0, waste = 0, made = 0;
        history[0] = new Point(stock, 0, 0, 0, 0, 0, 0, 0, steps(stock, setup.delta16));
        for (int stage = 1; stage < history.length; stage++) {
            var bill = pass(stock, stock - setup.protectedMb, DISH_COUNT * CAPACITY_MB - water, setup.delta16);
            stock -= bill.movedMb();
            water += bill.movedMb();
            int bank = bill.store(held / MAX_STEPS, held % MAX_STEPS);
            waste += held + bill.sixteenths() - bank;
            held = bank;
            // The near station draws first and the dry second one is only
            // a buffer for the rest. Current is never sampled before water.
            if (!setup.unplugged && made < ORDERS && water >= ELECTROLYSIS_MB) {
                int debit = Math.min(Math.min(RATED_W * TICKS / Electrical.TICKS_PER_SECOND, held / MAX_STEPS),
                        (made + 1) * Electrical.ELECTROLYSIS_J - spent);
                held -= debit * MAX_STEPS;
                spent += debit;
                if (spent == (made + 1) * Electrical.ELECTROLYSIS_J) {
                    water -= ELECTROLYSIS_MB;
                    made++;
                }
            }
            history[stage] = new Point(stock, water, setup.sourceMb - stock, spent, made,
                    held, waste, bill.movedMb(), steps(stock, setup.delta16));
        }
        return history[history.length - 1];
    }
}
