package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.SpurTrial.*;
import static io.github.tki_sor.veilmatics.simulation.SpurTrial.Lane.*;

/// This is the reversible plate over a two-belt installation, not a
/// replacement for the live arm, which still commits through belt offers.
public final class SpurTrialTest {
    public static void main(String[] args) {
        String[] cams = {"ABABABABABAB", "AABAABAABAAB", "AAAABAAAABAA", "AAAAAAAAAAAA", "AABBAABBAABB"};
        int states = 0;
        for (int cam = 0; cam < cams.length; cam++) {
            var run = new SpurTrial(cam, 0, 0);
            check(run.ticks(false) == BeltTransfer.finishTicks(LOT, 1, 2, false));
            check(run.ticks(true) * 2 == run.ticks(false));
            for (int i = 0; i < LOT; i++) {
                check(run.turn(i).lane() == (cams[cam].charAt(i) == 'B' ? SIDE : FRONT));
                check(run.at((float)run.contact(i)).routed() == i + 1);
            }
            for (int first = 0; first <= SpurRatchet.limit(cam); first++) {
                for (int flags = 0; flags < 16; flags++) {
                    run = new SpurTrial(cam, first, flags);
                    verify(run);
                    for (int p = 0; p <= run.steps(); p++) {
                        double phase = p / (double)run.steps();
                        var state = run.at(phase);
                        for (int toggle = 1; toggle <= 8; toggle *= 2) {
                            var changed = run.flip(phase, toggle);
                            verify(changed);
                            if (state.routed() < LOT) {
                                for (int i = 0; i < state.routed(); i++) {
                                    check(changed.turn(i).equals(run.turn(i)));
                                }
                                check(changed.turn(state.routed()).tooth() == state.next().tooth());
                                check(changed.turn(state.routed()).flags() == (flags ^ toggle));
                            }
                            states++;
                        }
                    }
                }
            }
        }
        // Jam after the first pair. The first side-bound piece must wait
        // over the switch until space returns. No complete pair may split.
        var jam = TWIN.flip(TWIN.contact(1), SIDE_CLOSED);
        check(jam.steps() == 6 && jam.blocked() && jam.contacts() == 3);
        var held = jam.at(1);
        check(held.waiting() && held.approaching() && held.routed() == 2);
        check(held.front() == 2 && held.side() == 0 && held.source() == 9);
        var clear = jam.flip(1, SIDE_CLOSED);
        check(!clear.blocked() && clear.turn(2).lane() == SIDE);
        check(clear.at(1).front() == 6 && clear.at(1).side() == 6);
        // Forcing a straight bypass while blocked never advances the drum.
        var bypass = jam.flip(1, BYPASS);
        check(!bypass.blocked() && bypass.at(1).front() == 12 && bypass.at(1).next().tooth() == 2);
        var locked = bypass.flip(bypass.contact(4), BYPASS);
        var resumed = locked.flip(locked.contact(4), SIDE_CLOSED);
        check(resumed.turn(4).inactive() && resumed.turn(5).lane() == SIDE && resumed.turn(6).lane() == SIDE);
        // Plain priority may spill with a connected but full branch. A
        // missing branch is different: its tooth cannot be counted.
        var side = new SpurTrial(0, 0, SIDE_CLOSED);
        check(side.turn(1).overflow() && side.turn(2).tooth() == 1);
        check(side.flip(side.contact(6), SIDE_CLOSED).turn(7).lane() == SIDE);
        check(new SpurTrial(0, 0, UNPLUGGED).at(1).next().tooth() == 0);
        System.out.println("Spur: " + states + " setting edits; all order, replay and stall checks passed");
    }

    private static void verify(SpurTrial run) {
        for (int k = 0; k <= 3 * run.steps(); k++) {
            var s = run.at((float)k / (3 * run.steps()));
            check(s.source() >= 0 && s.front() >= 0 && s.side() >= 0);
            check(s.progress() >= 0 && s.progress() <= 1);
            check(!s.approaching() || s.moving() == WAIT);
            check(s.source() + s.front() + s.side() + (s.approaching() || s.moving() != WAIT ? 1 : 0) == LOT);
            check(s.routed() == s.front() + s.side() + (s.moving() == WAIT ? 0 : 1));
            check(!s.waiting() || s.next().lane() == WAIT);
            check(!s.finished() || s.front() + s.side() == LOT);
        }
        check(run.blocked() ? run.at(1).waiting() : run.at(1).finished());
    }

    private static void check(boolean result) {
        if (!result) throw new AssertionError();
    }
}
