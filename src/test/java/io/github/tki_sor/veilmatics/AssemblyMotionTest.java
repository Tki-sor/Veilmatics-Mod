package io.github.tki_sor.veilmatics;

import static io.github.tki_sor.veilmatics.simulation.AssemblyMotion.*;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;

/// Check poses throughout both paid speeds, old electric credit during four-up
/// assembly, late observers, and clearance in tightly packed workshop lanes.
public final class AssemblyMotionTest {
    private AssemblyMotionTest() {}

    public static void main(String[] args) {
        GripperMotionTest.verify();
        FittingMotionTest.verify();
        TrayRunTest.verify();
        for (boolean fast : new boolean[]{false, true}) {
            int period = Electrical.workshopTicks(fast);
            int slice = PowerWindow.TICKS;
            for (int tick = 0; tick < period; tick++) {
                int paid = (tick / slice + 1) * slice;
                int stored = Electrical.ASSEMBLY_J * (paid % period) / period;
                for (int sample = 0; sample <= 8; sample++) {
                    float partial = sample / 8f;
                    double expected = (tick + partial) / period;
                    float progress = phase(true,fast,stored,0,tick % slice,partial);
                    expect(expected,progress);
                    expect(0,phase(false,fast,stored,0,tick % slice,partial));
                    if (ejecting(true,stored,0) != (paid == period) || ejecting(false,stored,0))
                        throw new AssertionError("unearned output");
                    if (!fast) {
                        for (int charge : new int[]{0, 1000, 3000}) {
                            expect(expected,phase(true,true,charge,paid,tick % slice,partial));
                            expect(0,phase(false,true,charge,paid,tick % slice,partial));
                            if (ejecting(true,charge,paid) != (paid == period))
                                throw new AssertionError("quadrant follows a suspended grid charge");
                        }
                    }
                }
            }
        }
        for (int step = 0; step <= 4000; step++) {
            float t = step / 4000f;
            var left = arm(false,t);
            var right = arm(true,t);
            check(left);
            check(right);
            if (left.jawX() + 1.62f > right.jawX()) throw new AssertionError("tool jaws overlap");
            if (t <= .75f) expect(0,discharge(t));
            if (t == 0 || t == 1) expect(0,joint(t));
        }
        expect(0,phase(true,false,1000,0,-3,.5f));
        expect(.25f,phase(true,false,1000,0,200,.5f));
        expect(1,phase(true,false,0,0,200,.5f));
        System.out.println("Assembly: 4,001 twin-arm poses and three drives verified");
    }

    private static void check(Arm arm) {
        if (arm.elbowX() < 1.1f || arm.elbowX() > 14.9f || arm.jawY() < 6.51f
                || arm.jawZ() < 1 || arm.jawZ() > 15) throw new AssertionError("outside table");
        expect(LINK,Math.hypot(arm.elbowX()-arm.anchorX(), arm.elbowZ()-SHOULDER_Z));
        expect(LINK,Math.hypot(arm.elbowX()-arm.jawX(),arm.elbowZ()-arm.jawZ()));
    }

    private static void expect(double a, double b) {
        if (!Double.isFinite(b) || Math.abs(a-b) > 1e-5) throw new AssertionError(a+" != "+b);
    }
}
