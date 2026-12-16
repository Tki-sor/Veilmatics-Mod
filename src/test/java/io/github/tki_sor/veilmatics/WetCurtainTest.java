package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.CondensingJacket;
import io.github.tki_sor.veilmatics.simulation.WetCurtain;

/// A hard reserve, a fractional last shot and dry cooling can only reduce
/// consumption. No overshoot is carried forward as free cooling.
public final class WetCurtainTest {
    private static void check(boolean value) {
        if (!value) throw new AssertionError("cooling curtain balance");
    }

    public static void main(String[] args) {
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
