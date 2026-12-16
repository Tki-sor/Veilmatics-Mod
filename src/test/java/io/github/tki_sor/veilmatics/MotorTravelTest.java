package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.press.MotorTravel;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import java.util.Random;

public final class MotorTravelTest {
    private MotorTravelTest() {}

    public static void main(String[] args) {
        int cases = 0;
        for (int a = -1; a <= MotorTravel.STEPS; ++a) {
            for (int b = -1; b <= MotorTravel.STEPS; ++b) {
                int n = MotorTravel.spent(a, b);
                boolean valid = a >= 0 && a < MotorTravel.STEPS && b >= 0 && b < MotorTravel.STEPS;
                int gap = a >= b ? a - b : MotorTravel.STEPS + a - b;
                int paired = MotorTravel.spent(a, b, true);
                if (paired != (valid && gap > 0 && gap <= 4 ? gap : 0)) throw new AssertionError("fork " + a + "/" + b);
                if (paired > 2) near(MotorTravel.duration(paired), PressRule.STEP_TICKS);
                if (n != (valid && gap > 0 && gap <= 2 ? gap : 0)) throw new AssertionError(a + "→" + b);
                ++cases;
            }
        }
        Random r = new Random(0x1212007);
        int reserve = 0;
        double angle = 0;
        for (int i = 0; i < 20_000; ++i) {
            int cost = r.nextBoolean() ? 1 : 2;
            int after = (reserve + MotorTravel.STEPS - cost) % MotorTravel.STEPS;
            int n = MotorTravel.spent(reserve, after);
            if (n != cost) throw new AssertionError("Missed work");
            float duration = n * PressRule.STEP_TICKS / 2f;
            double start = MotorTravel.degrees(reserve, n, 0);
            near(Math.IEEEremainder(start - angle, 360), 0);
            for (int k = 0; k <= 10; ++k) {
                float age = k * duration / 10;
                near(MotorTravel.degrees(reserve, n, age), start + k * 36d * n / MotorTravel.STEPS);
                near(MotorTravel.rack(after, n, age), Math.min(1, (after + n * (1 - k / 10.)) / MotorTravel.STEPS));
                float engaged = MotorTravel.engagement(0, n, age);
                if (engaged < 0 || engaged > 1) throw new AssertionError("Escaped housing");
            }
            angle += 360d * n / MotorTravel.STEPS;
            near(MotorTravel.engagement(0, n, duration), 1);
            near(MotorTravel.engagement(1, n, duration + MotorTravel.REST_TICKS), 0);
            near(MotorTravel.degrees(reserve, n, duration + 2000), MotorTravel.degrees(reserve, n, duration));
            near(MotorTravel.engagement(1, 0, duration), 0);
            near(MotorTravel.engagement(.45f, n, 0), .45f);
            reserve = after;
        }
        System.out.println("Motor travel: " + cases + " transitions and 20,000 metered steps OK");
    }

    private static void near(double actual, double expected) {
        if (Math.abs(actual - expected) > .0001) throw new AssertionError(actual + " ≠ " + expected);
    }
}
