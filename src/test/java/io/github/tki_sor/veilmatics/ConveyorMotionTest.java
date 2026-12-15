package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;

public final class ConveyorMotionTest {
    private ConveyorMotionTest() {}

    public static void main(String[] args) {
        for (boolean incoming : new boolean[]{false, true}) {
            for (boolean outgoing : new boolean[]{false, true}) {
                float prior = ConveyorMotion.position(0, incoming, outgoing);
                check(prior == (incoming ? -.5F : 0F));
                for (int i = 1; i <= 1024; i++) {
                    float p = ConveyorMotion.position(i / 1024F, incoming, outgoing);
                    check(p > prior && p - prior <= 2F / 1024F);
                    prior = p;
                }
                check(prior == (outgoing ? .5F : 1F));
                check(prior == 1 + ConveyorMotion.position(0, outgoing, false));
            }
        }
        // A fast sorter can receive the following parcel while a plain belt is still
        // moving this one. Even with both at their extremes the next item stays behind.
        for (int tick = 0; tick <= 256; tick++) {
            float t = tick / 256F;
            float leading = 1 + ConveyorMotion.position(t * .5F, true, false);
            check(leading - ConveyorMotion.position(t, false, true) >= .5F);
        }
        for (int ticks : new int[]{4, 8}) {
            check(ConveyorMotion.rollerLift(ticks + 2, ticks) == 0);
            check(ConveyorMotion.rollerLift(ticks + 4, ticks) == .5F);
            check(ConveyorMotion.rollerLift(ticks + 6, ticks) == 1);
        }
        for (int mm = 25; mm <= 250; mm++) {
            float r = mm / 1000F;
            float stop = ConveyorMotion.terminal(1, r, false);
            float bend = ConveyorMotion.terminal(1, r, true);
            check(stop >= .5 && 1 - stop > r);
            check(bend >= .5 && .5 * Math.cos(bend * Math.PI / 2) > r);
            check(ConveyorMotion.terminal(.48F, r, true) == .48F);
            for (int incoming = -1; incoming <= 1; incoming++) {
                for (int outgoing = -1; outgoing <= 1; outgoing++) {
                    float seam = ConveyorMotion.edge(r, 0, incoming, outgoing);
                    check(seam == (incoming + outgoing) * .5F);
                    float lifted = ConveyorMotion.rise(r, 0, incoming, outgoing, seam);
                    check(Math.abs(lifted - ConveyorMotion.rise(r, 0, -outgoing, -incoming, -seam)) < 1e-5);
                    check(ConveyorMotion.edge(r, r, incoming, outgoing) == incoming);
                    check(ConveyorMotion.rise(r, r, incoming, outgoing, incoming) < 1e-5);
                    for (int i = 0; i <= 20; i++) {
                        float d = r * i / 20;
                        float slope = ConveyorMotion.edge(r, d, incoming, outgoing);
                        float h = ConveyorMotion.rise(r, d, incoming, outgoing, slope);
                        float span = r / (float)Math.sqrt(1 + slope*slope);
                        for (int j = -10; j <= 10; j++) {
                            float x = span * j / 10;
                            float road = Math.min(d, x) * incoming + Math.max(0, x - d) * outgoing;
                            check(h + slope*x + 1e-5 >= road);
                        }
                    }
                }
            }
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
