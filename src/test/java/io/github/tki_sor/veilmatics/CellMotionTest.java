package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;

/// Guard against the real machine appearing to run for free, especially when a
/// world is paused, a player joins mid-stroke or power runs out after a payment.
public final class CellMotionTest {
    private CellMotionTest() {}

    public static void main(String[] args) {
        for (boolean boost : new boolean[]{false, true}) {
            int ticks = Electrical.workshopTicks(boost);
            int window = PowerWindow.TICKS;
            int cost = Electrical.ELECTROLYSIS_J;
            int deposit = cost * window / ticks;
            for (int t = 0; t < ticks; t++) {
                int paid = ((t / window + 1) * deposit) % cost;
                int age = t % window;
                for (int i = 0; i <= 4; i++) {
                    float partial = i / 4f;
                    float phase = CellMotion.phase(true, boost, paid, age, partial);
                    eq((t + partial) / ticks, phase, "paid interpolation");
                    eq(0, CellMotion.phase(false, boost, paid, age, partial), "idle with retained credit");
                    within(CellMotion.stroke(phase));
                    within(CellMotion.current(phase));
                    within(CellMotion.eject(phase));
                }
            }
            eq(0, CellMotion.phase(true, boost, deposit, -1, .8f), "client behind");
            eq(deposit / (float) cost, CellMotion.phase(true, boost, deposit, 120, .2f), "client ahead");
            eq(1, CellMotion.phase(true, boost, 0, window, 0), "last window");
            eq(0, CellMotion.phase(true, boost, 17, 0, 0), "partial deposit");
            eq(17f / cost, CellMotion.phase(true, boost, 17, window, 0), "partial work");
        }
        for (float p : new float[]{0f, 1f}) {
            eq(0, CellMotion.stroke(p), "open");
            eq(0, CellMotion.current(p), "no spark");
        }
        eq(1, CellMotion.current(.45f), "reaction");
        eq(1, CellMotion.stroke(.45f), "electrodes submerged");
        eq(0, CellMotion.eject(.7f), "product not yet released");
        eq(1, CellMotion.eject(1), "release");
        float previous = CellMotion.surface(0);
        for (int mb = ProcessWater.ELECTROLYSIS_MB; mb <= ProcessWater.CAPACITY_MB;
             mb += ProcessWater.ELECTROLYSIS_MB) {
            float height = CellMotion.surface(mb / (float) ProcessWater.CAPACITY_MB);
            if (height <= previous || height >= 9.2f) throw new AssertionError("glass bounds: " + mb);
            previous = height;
        }
        eq(CellMotion.surface(1), CellMotion.surface(2), "overflow");
        eq(CellMotion.surface(0), CellMotion.surface(-1), "dry");
        System.out.println("Cell motion: 20/40 tick handover, paid work, idle, lag and glass levels OK.");
    }

    private static void within(float actual) {
        if (!(actual >= 0 && actual <= 1)) throw new AssertionError("phase: " + actual);
    }

    private static void eq(float expected, float actual, String name) {
        if (!(Math.abs(expected - actual) < 1e-5f)) {
            throw new AssertionError(name + ": " + actual + " vs " + expected);
        }
    }
}
