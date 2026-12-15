package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.WindStroke;

public final class WindStrokeTest {
    private WindStrokeTest() {}

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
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
