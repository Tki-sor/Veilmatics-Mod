package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.ReserveValve;
import io.github.tki_sor.veilmatics.simulation.StrokeDial;

public final class StrokeDialTest {
    private static void close(float value, double want) {
        if (!Float.isFinite(value) || Math.abs(value-want) > 0.000001) throw new AssertionError(value + " != " + want);
    }
    public static void main(String[] args) {
        var dial = new StrokeDial(4000, 8);
        close(dial.sample(0,false,7),0);
        close(dial.sample(1000,true,8),0);
        close(dial.sample(1000,true,12),.125);
        close(dial.sample(1000,true,99),.25);
        close(dial.sample(3000,true,100),.25);
        close(dial.sample(3000,true,108),.75);
        close(dial.sample(0,true,110),.75);
        close(dial.sample(0,true,114),.875);
        close(dial.sample(0,true,118),0);
        close(dial.sample(3000,true,120),0);
        close(dial.sample(3000,false,122),.75);
        close(dial.sample(3000,false,240),.75);
        close(dial.sample(5500,true,1),1);
        close(dial.sample(-80,false,2),0);
        for (int detent = 0; detent <= ReserveValve.STEPS; ++detent) {
            for (int sub = -29; sub <= 29; sub++) {
                double y = 138 - 6 * detent + sub / 10.0;
                if (StrokeDial.setting(y,42,138) != detent) throw new AssertionError(y);
            }
        }
        if (StrokeDial.setting(400,42,138) != 0 || StrokeDial.setting(-22,42,138) != ReserveValve.STEPS)
            throw new AssertionError("outside glass");
        System.out.println("Live meter: paid strokes, reset, freeze, 17 settings and 1,003 pointer samples OK");
    }
}
