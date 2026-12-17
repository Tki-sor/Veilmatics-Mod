package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import io.github.tki_sor.veilmatics.simulation.OutfeedTrial;
import io.github.tki_sor.veilmatics.simulation.TrayRun;

/// The dial must distinguish an empty die from a slower inlet. It also
/// has to close perfectly when scrubbed past one complete pair.
final class TrayRunTest {
    private TrayRunTest() {}

    static void verify() {
        int[] plates = {24, 48, 60, 150, 120};
        int sum = 0;
        for (int side = 0; side < 12; side++) for (int mode = 0; mode < plates.length; mode++) {
            boolean paired = (side & 1) != 0;
            boolean fastCopper = (side & 2) != 0;
            boolean unit = side / 4 == TrayRun.Outlet.BELT.ordinal();
            var run = TrayRun.of(mode, fastCopper, paired, side / 4);
            check(run.outlet().ordinal() == side / 4 && run.nextOutlet() == (side / 4 + 1) % 3);
            int copper = fastCopper ? 150 : 75;
            int nominal = paired ? 120 : 60;
            int intake = Math.min(nominal, Math.min(copper, plates[mode]));
            int physical = Math.min(intake, unit ? (paired ? 80 : 48) : nominal);
            check(run.toBelt() == unit);
            check((run.bottleneck() == TrayRun.Limit.SLIDE) == (intake > physical));
            check(run.periodTicks() >= AssemblyClock.dispatchTicks(paired, 2, unit));
            check(run.plates() == plates[mode] && run.copper() == copper && run.shafts() == 75);
            check(run.capacity() == nominal && run.trays() == physical && run.periodTicks() * physical == 2400);
            check(run.connectedW() == (paired ? 2000 : 1000) + (mode == 3 ? 0 : mode == 4 ? 800 : 400));
            check(run.joules() == (mode == 3 ? 2000 : 2800));
            check(Math.abs(run.meanW() * 60 - run.joules() * physical / 2.0) < 1e-8);
            check(run.meanW() <= run.connectedW());
            check(run.flight(1).equals(run.flight(0)));
            int locate = 0, stamp = 0, both = 0;
            for (int tick = 0; tick < run.periodTicks(); tick++) {
                var state = run.flight((tick + .5) / run.periodTicks());
                if (state.aligning()) locate++;
                if (state.stamping()) stamp++;
                if (state.aligning() && state.stamping()) both++;
                sum++;
            }
            check(locate == 20 && stamp == 20 && both == Math.max(0, 40 - run.periodTicks()));
            check(paired || both == 0);
        }
        check(TrayRun.of(0, false, true).bottleneck() == TrayRun.Limit.PRESS);
        check(TrayRun.of(2, true, true).bottleneck() == TrayRun.Limit.PICKER);
        check(TrayRun.of(3, false, true).bottleneck() == TrayRun.Limit.COPPER);
        check(TrayRun.of(3, true, true).bottleneck() == TrayRun.Limit.PAIR);
        check(TrayRun.of(3, true, false).bottleneck() == TrayRun.Limit.SINGLE);
        check(AssemblyClock.cycleTicks(false) == 40 && AssemblyClock.cycleTicks(true) == 20);
        check(TrayRun.of(3, true, true, 1).trays() == 80 && TrayRun.of(3, true, true, 2).trays() == 120);
        var twin = TrayRun.of(4, true, true);
        check(twin.rotary() && twin.usesArm() && twin.trays() == 120);
        check(twin.joules() == 2_800 && twin.meanW() == 2_800);
        check(TrayRun.of(4, false, true).trays() == 75);
        check(TrayRun.of(4, true, false).trays() == 60);
        check(TrayRun.of(4, true, true, 1).trays() == 80);
        check(TrayRun.of(4, true, true, 2).trays() == 120);
        for (int age = -1; age <= 21; ++age) {
            check(AssemblyClock.indicated(age, false) == (age >= 0 && age < 10));
            check(AssemblyClock.indicated(age, true) == (age >= 0 && age < 12));
        }
        splitOutlets();
        System.out.println("Tray line: 60 inlet, station and dispatch settings, " + sum + " real-clock boundaries");
    }

    private static void splitOutlets() {
        for (int full = 0; full <= 3; full++) for (boolean pair : new boolean[]{false, true}) {
            var trial = new OutfeedTrial(full, pair);
            boolean jam = full == 3 || pair && full != 0;
            var end = trial.frame(1).load();
            check(end.held() == jam && end.empty() == !jam);
            check(end.cyan() == (jam || full == 1 ? 0 : full == 2 ? 2 : 1));
            check(end.copper() == (jam || full == 2 ? 0 : full == 1 ? 2 : 1));
            check(trial.ticks() == (full == 0 || jam ? 8 : 16));
            for (int t = 0; t <= trial.ticks(); t++) {
                double phase = t / (double) trial.ticks();
                var old = trial.frame(phase);
                check(old.load().cyan() + old.load().copper() + Integer.bitCount(old.load().wings()) == 2);
                if (old.load().empty()) continue;
                for (int next = 0; next < 4; next++) for (boolean mode : new boolean[]{false, true}) {
                    var resume = trial.change(phase, next, mode);
                    var open = resume.trial();
                    var start = open.frame(resume.phase());
                    check(start.load().equals(old.load()) && Math.abs(start.stroke() - old.stroke()) < .0001);
                    var finish = open.frame(1).load();
                    check(finish.cyan() + finish.copper() + Integer.bitCount(finish.wings()) == 2);
                    check(finish.cyan() >= old.load().cyan() && finish.copper() >= old.load().copper());
                    if (finish.held()) {
                        var unlocked = open.change(1, 0, mode).trial();
                        check(unlocked.first() == 5 && unlocked.frame(.99).load().held());
                        check(unlocked.frame(1).load().empty());
                    }
                }
            }
        }
        // Close the only open bay halfway through a crossing: the first
        // receipt stays put while the other piece turns back or waits.
        var run = new OutfeedTrial(2, false);
        var back = run.change(.75, 1, false).trial();
        check(back.frame(.5).load().wings() == 2 && back.frame(1).load().copper() == 1);
        var stop = run.change(.75, 1, true).trial();
        check(stop.frame(1).load().held() && stop.frame(1).load().cyan() == 1);
        var retry = stop.change(1, 1, false).trial();
        check(retry.ticks() == 13 && retry.frame(1).load().copper() == 1);
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Transfer tray cadence");
    }
}
