package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.thermal.AlloyFurnaceRule;
import io.github.tki_sor.veilmatics.simulation.thermal.AlloyStroke;

/// Fractional frames, stop positions and all boundaries; no world or client required.
public final class AlloyStrokeTest {
    public static void main(String[] args) {
        float last = 13.5f;
        int samples = 0;
        check(AlloyStroke.centre(0, 0) < 0 && AlloyStroke.centre(8, 1) < 0);
        for (int i = 1; i < AlloyFurnaceRule.STEPS; i++) {
            float start = AlloyStroke.centre(i, 0);
            check(Math.abs(start - last) < .00001f);
            for (int j = 0; j <= 2048; j++) {
                float tick = -1 + j * 12f / 2048;
                float t = AlloyStroke.travel(true, tick);
                float z = AlloyStroke.centre(i, t);
                check(t >= 0 && t <= 1 && z <= last + .00001f && z >= 2.49 && z <= 13.51);
                check(AlloyStroke.travel(false, tick) == 1 && AlloyStroke.die(i, false, t) == 0);
                check(AlloyStroke.die(i, true, t) >= 0 && AlloyStroke.die(i, true, t) <= 1);
                check(AlloyStroke.mist(false, t) == 0 && AlloyStroke.mist(true, t) >= 0);
                last = z; samples++;
            }
        }
        check(last == 2.5f && AlloyStroke.mist(true, 1) == 0);
        for (boolean wet : new boolean[] {false, true}) {
            int strokes = wet ? AlloyFurnaceRule.STEPS / 2 : AlloyFurnaceRule.STEPS;
            float z = AlloyStroke.centre(strokes - 1, 1);
            check(AlloyStroke.delivery(wet, 0) == z);
            for (int i = 1; i <= 128; i++) {
                float next = AlloyStroke.delivery(wet, i / 128f);
                check(next < z);
                z = next;
            }
            check(z + 1.93f <= 0);
        }
        check(AlloyStroke.mist(true, .5f) == 1 && AlloyStroke.die(2, true, .5f) == 1);
        System.out.println(samples + " alloy stroke samples passed");
    }
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
}
