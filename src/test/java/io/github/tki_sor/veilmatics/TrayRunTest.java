package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import io.github.tki_sor.veilmatics.simulation.TrayRun;

/// The dial must distinguish an empty die from a slower inlet. It also
/// has to close perfectly when scrubbed past one complete pair.
final class TrayRunTest {
    private TrayRunTest() {}

    static void verify() {
        int[] plates = {24, 48, 60, 150};
        int sum = 0;
        for (int side = 0; side < 8; side++) for (int mode = 0; mode < plates.length; mode++) {
            boolean paired = (side & 1) != 0;
            boolean fastCopper = (side & 2) != 0;
            boolean unit = (side & 4) != 0;
            var run = TrayRun.of(mode, fastCopper, paired, unit);
            int copper = fastCopper ? 150 : 75;
            int nominal = paired ? 120 : 60;
            int intake = Math.min(nominal, Math.min(copper, plates[mode]));
            int physical = Math.min(intake, unit ? (paired ? 80 : 48) : nominal);
            check(run.toBelt() == unit);
            check((run.bottleneck() == TrayRun.Limit.SLIDE) == (intake > physical));
            check(run.periodTicks() >= AssemblyClock.dispatchTicks(paired, 2, unit));
            check(run.plates() == plates[mode] && run.copper() == copper && run.shafts() == 75);
            check(run.capacity() == nominal && run.trays() == physical && run.periodTicks() * physical == 2400);
            check(run.connectedW() == (paired ? 2000 : 1000) + (mode == 3 ? 0 : 400));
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
        System.out.println("Tray line: 32 inlet, station and dispatch settings, " + sum + " real-clock boundaries");
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Transfer tray cadence");
    }
}
