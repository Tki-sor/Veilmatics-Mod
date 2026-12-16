package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.WindStroke;

public final class WindStrokeTest {
    private WindStrokeTest() {}

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void foldwings() {
        for (var rain : new boolean[] { false, true }) {
            int ticks = rain ? 30 : 40;
            check(Electrical.windCycleTicks(rain, true) == ticks, "One deployed bank per cycle");
            check(Electrical.windCycleTicks(rain) == ticks * 4, "Original turbines unchanged");
            int energy = 0, bank = 0;
            for (int t = 0; t < ticks * 4; t += 10) {
                energy += Electrical.windStepJ(t, rain, true);
                bank += Electrical.windStepJ(t, rain, false);
                if ((t + 10) % ticks == 0) check(energy == 4000 * (t + 10) / ticks, "Exact rainy remainder");
            }
            check(energy == 16_000 && bank == 4_000, "Four regular heads per wing");
            var rotor = new WindStroke();
            var remote = new WindStroke();
            check(rotor.extension(8, .5f) == 0, "Folded when unbuilt");
            for (int i = 0; i < 200; i++) {
                long when = 34L * i + 1_234_567_890_123L;
                float wing = rotor.extension(when, 0);
                boolean full = i % 5 == 2;
                check(rotor.drive(when, rain, full, true), "Bank turns under load");
                check(wing == rotor.extension(when, 0), "No motion discontinuity at hand-off");
                int span = full ? ticks : 10;
                check(rotor.extension(when + 6, 0) == 1, "Telescoping tips latch");
                check(rotor.extension(when + span + 8, 0) == 1, "Coast under spring tension");
                check(rotor.extension(when + span + 20, 0) == 0, "Idle rotor parks inside its cell");
                if ((i & 1) == 0) {
                    float partial = rotor.extension(when + 3, 0);
                    check(rotor.brake(when + 3), "Interlock");
                    check(rotor.extension(when + 3, 0) == partial, "Braking midway keeps rack position");
                }
                remote.restore(rotor.epoch(), rotor.packet());
                for (int t = 3; t < 40; t++) {
                    check(rotor.extension(when + t, .5f) == remote.extension(when + t, .5f), "Rack follows late join");
                    check(rotor.turns(when + t, .5f) == remote.turns(when + t, .5f), "Tip follows late join");
                }
            }
        }
    }

    public static void main(String[] args) {
        foldwings();
        var live = new WindStroke();
        var mirror = new WindStroke();
        check(!live.loaded(0) && live.turns(900, .5f) == 0, "No wind without delivered work");
        long now = 2_000_000_000_000L;
        for (int i = 0; i < 400; ++i) {
            boolean wet = i % 3 == 2;
            boolean direct = i % 19 == 0;
            float origin = live.turns(now, 0);
            check(live.drive(now, wet, direct), "First paid movement");
            check(live.turns(now, 0) == origin, "No jump across hand-offs or rain");
            check(!live.drive(now, wet, false), "No duplicate packet for several taps in one tick");
            int lease = direct ? (wet ? 120 : 160) : 10;
            check(live.loaded(now + lease - 1) && !live.loaded(now + lease), "Exact powered interval");
            mirror.restore(live.epoch(), live.packet());
            for (int t = 0; t < lease + WindStroke.COAST + 2; ++t) {
                for (float dt : new float[] { 0f, .25f, .5f, .75f }) {
                    check(live.turns(now + t, dt) == mirror.turns(now + t, dt), "Late observer phase");
                    float step = live.turns(now + t, dt + .25f) - live.turns(now + t, dt);
                    if (step < -.5f) step += 1;
                    check(step >= 0 && step < .0092f, "No jump or reverse");
                }
            }
            if (i % 11 == 1) {
                float before = live.turns(now + 3, 0);
                check(live.brake(now + 3) && !live.loaded(now + 3), "Redstone disengages under load");
                check(live.turns(now + 3, 0) == before, "Brake keeps phase");
            }
            now += lease + i % 13;
        }
        check(live.turns(now + 20, 0) == live.turns(now + 100_000, .5f), "Never free runs");
    }
}
