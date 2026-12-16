package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.ReserveValve;
import io.github.tki_sor.veilmatics.simulation.SteamMotion;
import io.github.tki_sor.veilmatics.simulation.StrokeDial;

public final class StrokeDialTest {
    private static void close(float value, double want) {
        if (!Float.isFinite(value) || Math.abs(value-want) > 0.000001) throw new AssertionError(value + " != " + want);
    }
    public static void main(String[] args) {
        for (long t : new long[]{0, 5, 16380, 16384, 212345678901L}) {
            int mark = SteamMotion.feedStamp(t,t);
            for (int i = 0; i < 20; i++) {
                close(SteamMotion.feedProgress(t + i / 2.0,mark),i / 20.0);
                close(SteamMotion.feedStamp(t + i / 2,t),mark);
            }
            close(SteamMotion.feedStamp(t+10,t),0);
            close(SteamMotion.feedProgress(t+10,mark),1);
            close(SteamMotion.feedProgress(t,0),1);
            close(SteamMotion.feedStamp(t,-1),0);
        }
        for (int spent=0; spent<=Electrical.STEAM_BATCH_J; spent+=25) {
            float phase = spent / (float) Electrical.STEAM_BATCH_J;
            close(SteamMotion.turns(phase), SteamMotion.radians(Electrical.STEAM_BATCH_J-spent,0,0)/(2*Math.PI));
        }
        var wheel = new SteamMotion.Flywheel();
        close(wheel.angle(0, 28_000, 4_000, 0), 0);
        close(wheel.angle(0, 28_000, 4_000, 1), Math.PI / 40);
        // No angular jump or speed notch when the next delivery arrives.
        close(wheel.angle(0, 28_000, 4_000, 10), .9 * Math.PI);
        close(wheel.angle(10, 24_000, 4_000, 0), .9 * Math.PI);
        close(wheel.angle(10, 24_000, 4_000, 1), Math.PI);
        close(wheel.angle(10, 24_000, 4_000, 11), 1.975 * Math.PI);
        close(wheel.angle(10, 24_000, 4_000, 12), 2 * Math.PI);
        close(wheel.angle(10, 24_000, 4_000, 112), 2 * Math.PI);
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
