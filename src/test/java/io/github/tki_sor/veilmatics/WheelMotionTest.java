package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.WheelMotion;

public final class WheelMotionTest {
    private static void check(boolean value) {
        if (!value) throw new AssertionError("mill direction, rest or continuity");
    }

    private static void same(double actual, double expected) {
        double turns = actual - expected;
        check(Math.abs(turns - Math.rint(turns)) < .000002);
    }

    public static void main(String[] args) {
        for (int sign : new int[] {-1, 1}) {
            check(WheelMotion.impulse(true, 0, -1, 0, 0, 0, sign) == -sign);
            check(WheelMotion.impulse(false, 0, -1, 0, sign, 0, 0) == sign);
            check(WheelMotion.impulse(true, 0, 1, 0, 0, 0, sign) == sign);
            check(WheelMotion.impulse(false, 0, 1, 0, sign, 0, 0) == -sign);
            check(WheelMotion.impulse(true, 0, 0, sign, 0, -1, 0) == sign);
            check(WheelMotion.impulse(false, sign, 0, 0, 0, -1, 0) == -sign);
        }
        WheelMotion rotation = new WheelMotion();
        long origin = 4_000_000_060L;
        long at = origin;
        double angle = Math.floorMod(origin, ProcessWater.PUMP_TICKS) * 1.0 / ProcessWater.PUMP_TICKS;
        check(rotation.needsContact(at));
        for (int i = 0; i < 1_000; i++) {
            int direction = switch (i % 29) {
                case 0, 1, 2, 3 -> 1;
                case 4, 5, 6, 7, 8, 9, 10 -> -1;
                default -> 0;
            };
            rotation.sample(at, direction);
            same(rotation.turns(at, 0), angle);
            for (int t = 0; t < 4; t++) {
                check(!rotation.needsContact(at));
                same(rotation.turns(at, .25f), angle + direction * .25 / ProcessWater.PUMP_TICKS);
                same(rotation.turns(at, 1), angle += direction * 1.0 / ProcessWater.PUMP_TICKS);
                at++;
            }
            check(rotation.needsContact(at));
        }
        check(rotation.needsContact(2));
        rotation.sample(2, 0);
        same(rotation.turns(3, .8f), 0);
        System.out.println("mill: 12 torque pairs and 4,000 ticks of stop / reverse / resume at long uptime passed");
    }
}
