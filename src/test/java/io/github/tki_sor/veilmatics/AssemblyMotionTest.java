package io.github.tki_sor.veilmatics;

import static io.github.tki_sor.veilmatics.simulation.AssemblyMotion.*;

import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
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
            expect(0, parked(fast, 0, 0));
            for (int n = slice; n < Electrical.WORKSHOP_TICKS; n += slice) {
                float held = parked(fast, 3_000, n);
                expect(phase(true, fast, 0, n, slice, 0), held);
                expect(held, phase(true, fast, 0, n + slice, 0, 0));
            }
            float finalStroke = phase(true,fast,0,0,0,0);
            for (int credit = 1; credit < Electrical.ASSEMBLY_J; credit++) {
                float held = parked(fast, credit, 0);
                expect(Math.min(finalStroke, credit / (float) Electrical.ASSEMBLY_J), held);
                expect(held, phase(true,fast,credit,0,slice,0));
                if (ejecting(false, credit, 0)) throw new AssertionError("inactive delivery");
            }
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
            if (t <= .75f) {
                expect(0,discharge(t));
                var tip = placement(right, t);
                for (float height : new float[]{5.66f, 5.91f, 6.04f}) {
                    if (tip.contact(height) < height - 1e-5f || tip.jawX() - .38f - .88f < left.jawX() + .34f)
                        throw new AssertionError("insert crossed the plate or clamp");
                    if (t >= .47f) expect(height, tip.contact(height));
                }
            }
            if (t == 0 || t == 1) expect(0,joint(t));
        }
        for (int step = 0; step <= 250; step++) {
            float t = .75f + step / 1000f;
            for (var port : Port.values()) {
                var load = carrier(port, t, false);
                checkRail(load);
                for (var socket : Port.values()) {
                    var cell = carrier(socket, t, true);
                    checkRail(cell);
                    float clearance = (load.span()+cell.span())/2 + .1f;
                    if (Math.abs(load.x()-cell.x()) < clearance && Math.abs(load.z()-cell.z()) < clearance
                            && Math.abs(load.y()-cell.y()) < .62f)
                        throw new AssertionError("shared socket collision: " + load + " " + cell);
                }
            }
        }
        expect(0,phase(true,false,1000,0,-3,.5f));
        expect(.25f,phase(true,false,1000,0,200,.5f));
        expect(1,phase(true,false,0,0,200,.5f));
        System.out.println("Assembly: 4,001 twin-arm poses and three drives verified");
    }

    private static void checkRail(Carrier c) {
        float edge = c.span() / 2 + .05f;
        if (c.x()-edge < 0 || c.x()+edge > 16 || c.z()-edge < 0 || c.z()+edge > 16 ||
                c.y() < 0 || c.y() + .38f > 16)
            throw new AssertionError("overhanging carrier " + c);
        if ((c.x()-edge < 1.32f || c.x()+edge > 14.68f) && c.y()-.24f < 5.88f)
            throw new AssertionError("side rail collision " + c);
        if (c.z()-edge < 2 && c.y()-.24f < 5.51f)
            throw new AssertionError("roller collision " + c);
        if (c.z()+edge > 10.92f && (c.y()-.24f < 8.16f || c.x()+edge > 11.05f))
            throw new AssertionError("clutch collision " + c);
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
