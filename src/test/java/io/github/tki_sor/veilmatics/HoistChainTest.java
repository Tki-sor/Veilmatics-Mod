package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.HoistChain;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel.Phase;

/// Resolve every paid detent, including the two empty strokes. No client clock
/// or world fixture is involved in this continuity/energy oracle.
public final class HoistChainTest {
    private HoistChainTest() {}

    public static void main(String[] args) {
        for (int source = 2; source <= 5; source++) {
            for (int dest = 2; dest <= 5; dest++) {
                for (int bay = 1; bay < OverheadTravel.MAX_SPAN; bay++) {
                    for (int tail = bay + 1; tail <= OverheadTravel.MAX_SPAN; tail++) {
                        trip(source, dest, bay, tail, true);
                        trip(source, dest, bay, tail, false);
                    }
                }
            }
        }
        var bad = new HoistChain(2, 2, 1);
        check(!bad.valid(OverheadTravel.pick(3)), "extra winding on an old line");
        check(!bad.valid(OverheadTravel.HOME), "bad detent on a parked crane");
        System.out.println("2,112 trips at all 16 depth pairs, early aborts, 11 pickup columns and 65 positions per detent");
    }

    private static void trip(int source, int dest, int bay, int tail, boolean abort) {
        var step = OverheadTravel.approach(bay);
        var chain = new HoistChain(source, dest, 0);
        int joules = 0;
        float y = 9.25F;
        float jaw = 0;
        int count = 0;
        while (step.phase() != Phase.HOME) {
            check(++count < 60, "jammed");
            check(chain.valid(step), "stroke cannot be saved");
            close(chain.payout(step, 0), y);
            close(chain.grip(step, 0), jaw);
            for (int sample = 1; sample <= 64; sample++) {
                float t = sample / 64F;
                float before = y;
                y = chain.payout(step, t);
                jaw = chain.grip(step, t);
                if (jaw > 0 && jaw < 1) close(y, before);
                if (step.phase() == Phase.DESCEND || step.phase() == Phase.LOWER)
                    check(y >= before, "line pulled on a descent");
                else if (step.phase() != Phase.PARK)
                    check(y <= before, "hook slipped");
            }
            if (chain.extendsStroke(step.phase())) {
                joules += chain.extensionCost(step.phase());
                chain = chain.extend(step.phase());
            } else {
                if (step.phase() == Phase.DESCEND || step.phase() == Phase.LOWER) {
                    int depth = step.phase() == Phase.DESCEND ? source : dest;
                    close(y, (depth - 2) * 16 + 9.25F);
                }
                if (step.phase() == Phase.DESCEND && abort) step = step.cancel();
                else {
                    joules += step.nextCost();
                    step = step.phase() == Phase.DESCEND ? step.collect(tail) : step.advance();
                }
                chain = chain.first();
            }
        }
        int wanted = abort ? 100 * (2 * bay + source - 2)
                : 100 * (bay + tail + dest - 2) + 500 * (tail - bay + source - 1);
        check(joules == wanted, "wrong bill " + joules + "/" + wanted);
        close(y, 9.25F);
        close(jaw, 0);
    }

    private static void close(float a, float b) { check(Math.abs(a - b) < 0.0001F, "pose discontinuity"); }
    private static void check(boolean ok, String reason) { if (!ok) throw new AssertionError(reason); }
}
