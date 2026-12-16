package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.CondensingJacket.*;

import io.github.tki_sor.veilmatics.simulation.planning.CondenserDuty;
import io.github.tki_sor.veilmatics.simulation.planning.FinTrial;

/// No real time or world needed. Compare the event-jump JEI clock to the
/// per-tick heat law and ensure a moved tower restores the old shutter.
public final class FinTrialTest {
    private static void require(boolean value) {
        if (!value) throw new AssertionError();
    }

    public static void main(String[] args) {
        int layouts = 0;
        for (int fixed = 0; fixed < 32; fixed++) for (int air = 0; air < 32; air++) {
            if ((fixed & air) != 0) continue;
            for (int measured = 0; measured <= Integer.bitCount(fixed) * 8; measured++) {
                var base = FinTrial.fromMachine(air, fixed, measured);
                for (int n = 0; n <= MAX_FINS; n++) {
                    var setup = base.stack(n);
                    require(setup.equals(FinTrial.unpack(setup.pack())));
                    require(setup.stack(0).equals(base));
                    var plan = setup.plan(1000, 0);
                    require(plan.finFaces() + plan.openFaces() <= 5);
                    require(plan.adjust(10, 0).openFaces() == 5 - plan.finFaces());
                    require(plan.adjust(0, 500).ducts() == plan.ducts());
                    for (int face = 0; face < 5; face++) {
                        var moved = setup.move(face);
                        if (setup.pinned(face)) require(moved.equals(setup) && setup.toggle(face).equals(setup));
                        else {
                            require(moved.trial(face) && moved.toggle(face).exposed() == air);
                            require((moved.exposed() & (1 << face)) == 0);
                        }
                    }
                    layouts++;
                }
            }
        }
        require(FinTrial.fromMachine(0, 0, 0).stack(4).plan(1000, 0).continuousW() == Electrical.STEAM_W);
        require(FinTrial.fromMachine(0, 1, 4).plan(1000, 0).continuousW() == 4000);
        int points = 0;
        for (int vents = 0; vents <= 16; vents++) for (int faces = 0; faces <= 3; faces++)
            for (int initial : new int[] {0, 15_999, 16_000, 27_000, 256_000})
                for (int water : new int[] {0, 999, 1000, 1250, 3600, 16000}) {
                    var setup = new CondenserDuty(water, faces, initial, 2, vents);
                    var state = setup.atStart();
                    int next = 0;
                    for (int t = 0; t <= 800; t++) {
                        if (t > 0) state = new CondensingJacket(water, state.afterTicks(1), faces, vents);
                        if (t >= next && state.canAccept()) {
                            state = new CondensingJacket(water, state.heatJ() + HEAT_PER_BATCH_J, faces, vents);
                            next = t + CondenserDuty.BURN_TICKS;
                        }
                        if (t % 31 == 0 || Math.abs(t - next) <= 1 || t == 800) {
                            var actual = setup.at(t);
                            require(actual.jacket().equals(state) && actual.generating() == (t < next));
                            points++;
                        }
                    }
                }
        System.out.println("Fins: " + layouts + " installations, " + points + " heat readings.");
    }
}
