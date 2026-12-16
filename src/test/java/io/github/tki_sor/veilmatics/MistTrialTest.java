package io.github.tki_sor.veilmatics;

import static io.github.tki_sor.veilmatics.simulation.CondensingJacket.*;
import static io.github.tki_sor.veilmatics.simulation.MistTrial.*;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.RESERVE_MB;

import io.github.tki_sor.veilmatics.simulation.MistTrial;
import io.github.tki_sor.veilmatics.simulation.WetCurtain;

/// Unit checks for the same 320-tick curve JEI displays. Test exact heat
/// and volume, not rounded labels or the phase of an unrelated animation.
public final class MistTrialTest {
    public static void main(String[] args) {
        var sealed = new MistTrial(new Setup(3000, 0, 0, 0, false, false));
        check(sealed.at(0).fired() == 1 && sealed.at(0).sprayMb() == 0, "first offer, not yet paid");
        check(sealed.at(1).lastDose() == 50 && sealed.at(1).heatJ() == 12000, "first discharge");
        check(sealed.at(79).heatJ() == 0 && sealed.at(80).fired() == 2, "ready by the next request");
        var end = sealed.at(TICKS);
        check(end.fired() == 4 && end.sprayMb() == 800 && end.heatJ() == 0, "four real charges");
        check(end.wetJ() == 64000 && end.waterMb() == 2200, "fully wet cost");
        var open = new MistTrial(new Setup(3000, 0, 0, DRY_STEPS, false, false));
        check(open.at(TICKS).airJ() == 64000 && open.at(TICKS).sprayMb() == 0, "natural cooling");
        check(open.other().fired() == 4 && open.other().sprayMb() > 0, "same work, extra water");
        var reserve = new MistTrial(new Setup(2001, 2000, 31, 0, false, false));
        check(reserve.at(1).waterMb() == 2000 && reserve.at(1).wetJ() == 80, "respect high mark");
        var partial = new MistTrial(new Setup(1001, 0, 31, 0, false, true));
        check(partial.at(1).waterMb() == 1000 && partial.at(1).wetJ() == 31, "exact final joules");
        var unprimed = new MistTrial(new Setup(999, 0, 0, 8, false, false));
        check(unprimed.at(TICKS).fired() == 0, "no self-priming");

        int steps = 0;
        for (int amount : new int[]{0, 999, 1000, 1001, 1250, 1999, 2000, 2001, 4275, 16000, 16001, 48000})
            for (int floor : new int[]{0, 1000, 2000, 16000}) for (int residual : new int[]{0, 11, 16000, 138301, MAX_HEAT_J})
                for (int dry : new int[]{0, 1, 2, 4, 7, 8, 10, 16, 37})
                    for (int flag = 0; flag < 4; flag++) {
                        var setup = new Setup(amount, floor, residual, dry, (flag & 1) != 0, (flag & 2) != 0);
                        var trial = new MistTrial(setup);
                        check(new MistTrial(setup.opposite()).at(TICKS).equals(trial.other()), "comparison diverged");
                        int last = -WetCurtain.PERIOD, spent = 0, power = 0, fired = 0;
                        for (int t = 0; t <= TICKS; ++t) {
                            var s = trial.at(t);
                            check(tick((double)t / TICKS) == t, "scrub");
                            check(s.heatJ() >= 0 && s.fired() <= 4 && s.fired() >= fired, "order");
                            check(amount == s.waterMb() + s.sprayMb(), "water");
                            check(residual + s.fired() * HEAT_PER_BATCH_J == s.heatJ() + s.wetJ() + s.airJ(), "heat");
                            check(s.waterMb() >= Math.min(amount, setup.protectedMb()), "protected");
                            check(s.capacityJ() == Math.min(s.waterMb(), RESERVE_MB) * HEAT_PER_BATCH_J / MIN_WATER_MB, "sump only");
                            int debit = s.sprayMb() - spent;
                            if (debit > 0) {
                                check(!setup.blocked() && t - last >= WetCurtain.PERIOD && s.wet(t), "duty");
                                check(s.lastDose() == debit && debit <= WetCurtain.DOSE_MB, "volume");
                                check(s.wetJ() > power && s.wetJ() - power <= debit * WetCurtain.J_PER_MB, "heat paid");
                                last = t;
                            } else check(s.wetJ() == power, "no free cooling");
                            spent = s.sprayMb();
                            power = s.wetJ();
                            fired = s.fired();
                            ++steps;
                        }
                    }
        System.out.println("MistTrial: " + steps + " meter points, all balanced");
    }

    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
    }
}
