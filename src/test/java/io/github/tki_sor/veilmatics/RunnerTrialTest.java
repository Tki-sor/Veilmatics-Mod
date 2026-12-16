package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.HeadDrop;
import io.github.tki_sor.veilmatics.simulation.RunnerTrial;
import io.github.tki_sor.veilmatics.simulation.RunnerTrial.Setup;
import io.github.tki_sor.veilmatics.simulation.TowerHead;
import java.util.Random;

public final class RunnerTrialTest {
    public static void main(String[] args) {
        var r = new RunnerTrial(new Setup(48_000, 0, 8, false));
        var end = r.at(200);
        check(end.storeJ() == 500 && end.suppliedJ() == 8000 && end.plates() == 2);
        check(end.totalMb() == 8500 && end.filledMb() == 8000 && end.leftMb() == 39500);
        check(r.comparison().storeJ() == 4000 && r.comparison().spilledUnits() == 64_000);
        check(r.comparison().suppliedJ() == 0 && r.comparison().totalMb() == 8000);
        check(new RunnerTrial(new Setup(16_000,0,-13,false)).at(190).totalMb() == 0);
        check(new RunnerTrial(new Setup(16_000,15_750,8,false)).at(190).totalMb() == 250);
        var column = new RunnerTrial(new Setup(4_375,0,40,false));
        check(column.at(0).headSteps() > 8);
        check(column.at(200).totalMb() == 4_375 && column.at(200).leftMb() == 0);
        check(new RunnerTrial(new Setup(4_375,0,-40,false)).at(200).totalMb() == 0);
        var rng = new Random(7_371_384);
        for (int i = 0; i < 30_000; ++i) {
            var seed = new Setup(rng.nextInt(TowerHead.MAX_MB + 500),rng.nextInt(17)*1000,
                    8+rng.nextInt(-10,25)*8-(rng.nextBoolean()?5:0),rng.nextBoolean());
            var run = new RunnerTrial(seed);
            for (int t = 0; t <= RunnerTrial.PERIOD; t+=10) {
                var p = run.at(t);
                check(p.totalMb() + p.leftMb() == seed.sourceMb());
                check(p.totalMb() == 250*p.plates() + p.filledMb());
                check(p.totalMb() <= Math.max(0, seed.sourceMb() - seed.protectedMb()));
                check(p.filledMb() <= 8000 && p.storeJ() <= HeadDrop.CAPACITY_J && p.suppliedJ() <= 8000);
                check(16*p.suppliedJ() + p.heldUnits() + p.spilledUnits() <= 16*p.totalMb());
                check(!seed.unplugged() || p.suppliedJ() == 0 && p.plates() == 0);
                if (t == 0) continue;
                var prev = run.at(t-10);
                var current = HeadDrop.pass(prev.leftMb(),prev.leftMb()-seed.protectedMb(),8000-prev.filledMb(),seed.delta16());
                check(16*(p.suppliedJ()-prev.suppliedJ()) + p.heldUnits()-prev.heldUnits()
                        + p.spilledUnits()-prev.spilledUnits() == current.sixteenths());
                check(p.movedMb() == current.movedMb() && p.leftMb() + p.movedMb() == prev.leftMb());
            }
        }
        System.out.println("RunnerTrial: 630000 production and bypass checkpoints balanced");
    }
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
}
