package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.CondensingJacket;
import io.github.tki_sor.veilmatics.simulation.WetCurtain;

/// A hard reserve, a fractional last shot and dry cooling can only reduce
/// consumption. No overshoot is carried forward as free cooling.
public final class WetCurtainTest {
    private static void check(boolean value) {
        if (!value) throw new AssertionError("cooling curtain balance");
    }

    private static void rollingMeter() {
        for (int origin = 0; origin < 80; origin++) {
            var ledger = new WetCurtain.Ledger();
            ledger.attach(origin);
            check(ledger.ready(origin));
            for (int i = 0; i < 4; i++) {
                ledger.post(origin + 20 * i, 50, i == 0 ? 3970 : 4000);
                check(!ledger.ready(origin + 20 * i + 19));
            }
            var young = ledger.read(origin + 79, WetCurtain.Status.ACTIVE);
            check(!young.fullWindow() && young.heatJ() == 15970 && young.waterMb() == 200);
            var rolled = ledger.read(origin + 80, WetCurtain.Status.READY);
            check(rolled.fullWindow() && rolled.heatJ() == 12000 && rolled.waterMb() == 150);
            ledger.post(origin + 82, 1, 20);
            var partial = ledger.read(origin + 82, WetCurtain.Status.DRY);
            check(partial.heatJ() == 12020 && partial.waterMb() == 151);
            ledger.detach();
            var fresh = ledger.read(origin + 93, WetCurtain.Status.READY);
            check(!fresh.fullWindow() && fresh.heatJ() == 0 && fresh.waterMb() == 0);
            check(!ledger.ready(origin + 101) && ledger.ready(origin + 102));
            ledger.post(origin + 102, 27, 2160);
            check(ledger.read(origin + 181, WetCurtain.Status.BLOCKED).heatJ() == 2160);
            check(ledger.read(origin + 182, WetCurtain.Status.DRY).heatJ() == 0);
        }
    }

    public static void main(String[] args) {
        rollingMeter();
        check(WetCurtain.POWER_W == 4000 && WetCurtain.PERIOD == 20);
        int count = 0;
        int[] floors = {0, 1000, 2000, 16000};
        for (int vents = 0; vents <= 8; ++vents) {
            for (int heat = 0; heat <= 16_000; ++heat) {
                var j = new CondensingJacket(16000, heat, vents / 2, vents % 2);
                int need = WetCurtain.demand(j, false);
                check(need >= 0 && need <= 50 && need <= WetCurtain.demand(j, true));
                int excess = Math.max(0, heat - 2000 * vents);
                check(need == Math.min(50, (excess + 79) / 80));
                for (int floor : floors) {
                    int stock = Math.max(1000, floor) + heat % 53;
                    int amount = WetCurtain.draw(j, false, stock, floor);
                    check(stock - amount >= 1000 && stock - amount >= floor);
                    check(amount == Math.min(need, heat % 53));
                    check(WetCurtain.after(heat, amount) == Math.max(0, heat - 80 * amount));
                    ++count;
                }
            }
        }
        int heat = 16000, water = 1200;
        for (int i = 0; i < 4; ++i) {
            int shot = WetCurtain.draw(new CondensingJacket(water, heat, 0), false, water, 0);
            heat = WetCurtain.after(heat, shot);
            water -= shot;
        }
        check(heat == 0 && water == 1000 && WetCurtain.BATCH_MB == 200);
        check(WetCurtain.draw(new CondensingJacket(999, 8000, 0), true, 16000, 0) == 0);
        check(WetCurtain.draw(new CondensingJacket(16000, 8000, 0), false, 16017, 16000) == 17);
        System.out.println("Wetted cooling: " + count + " trim steps; sealed charge, prime and raised reserve passed");
    }
}
