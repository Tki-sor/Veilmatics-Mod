package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.CondensingJacket.BANK_SIZE;
import static io.github.tki_sor.veilmatics.simulation.CondensingJacket.HEAT_PER_BATCH_J;
import static io.github.tki_sor.veilmatics.simulation.CondensingJacket.REARM_TICKS;
import static io.github.tki_sor.veilmatics.simulation.RecoveryTrial.*;

public class RecoveryTrialTest {
    public static void main(String[] args) {
        var checks = 0;
        for (int delay = 0; delay <= SLOTS; delay++) for (int open = 0; open <= AREAS; open++)
            for (boolean held : new boolean[] {false, true}) {
                var tape = new RecoveryTrial(delay, open, held);
                int mask = 0;
                for (int tick = 0; tick <= END; tick++) {
                    var s = tape.tick(tick);
                    int paid = Integer.bitCount(s.fires());
                    check(tape.at((float) phase(tick)) == s);
                    check(s.hot() >= 0 && s.hot() <= BANK_SIZE);
                    check(s.jacketJ() >= 0 && s.jacketJ() <= HEAT_PER_BATCH_J);
                    check(s.bankJ() + s.jacketJ() + s.lostJ() + s.inUse() * BANK_SIZE * HEAT_PER_BATCH_J
                            == paid * HEAT_PER_BATCH_J);
                    check((s.fires() & mask) == mask);
                    if (s.fires() != mask)
                        check(tick % PERIOD == 0 && tick < END && s.fired(s.slot()));
                    if (held) check(s.hot() == 0 && s.inUse() == 0);
                    if (s.inUse() > 0) check(tick > delay * PERIOD && tick > 3 * PERIOD);
                    mask = s.fires();
                    checks++;
                }
                check(tape.at(1) == tape.tick(END));
            }
        var all = new RecoveryTrial(0, 0, false).at(1);
        check(all.steel() == 2 && all.powerJ() == 256_000 && all.hot() == 0);
        var shut = new RecoveryTrial(8, 0, false).at(1);
        check(shut.fires() == 31 && shut.hot() == 4 && shut.jacketJ() == 16_000);
        var late = new RecoveryTrial(5, 0, false);
        int out = late.at(1).spentAt();
        check(!late.tick(END).fired(5));
        check(late.tick(out).hot() == 0 && late.tick(out).jacketJ() == 16_000);
        check(late.tick(out + REARM_TICKS).hot() == 1 && late.tick(out + REARM_TICKS).jacketJ() == 0);
        check(new RecoveryTrial(5, 1, false).tick(out + REARM_TICKS).hot() == 0);
        for (int vents = 0; vents <= 4; vents++) {
            var locked = new RecoveryTrial(0, vents, true).at(1);
            check(Integer.bitCount(locked.fires()) == new int[] {1, 2, 4, 4, 8}[vents]);
        }
        System.out.println(checks + " heat-ledger checks plus blocked, back-feed and redstone passed");
    }
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Thermal trial");
    }
}
