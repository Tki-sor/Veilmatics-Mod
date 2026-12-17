package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;

public final class ConveyorMotionTest {
    private ConveyorMotionTest() {}

    public static void main(String[] args) {
        dockedTurn();
        dieTransfer();
        trialRoute();
        for (int lane = -18; lane <= 18; lane++) {
            for (int origin = -64; origin <= 64; origin++) {
                int points = 0;
                for (int step = 0; step < 8; step++) {
                    if (!ConveyorMotion.serviceBearing(origin + step, lane)) continue;
                    check(!ConveyorMotion.serviceBearing(origin + step, lane + 1));
                    check(ConveyorMotion.serviceBearing(origin + step + 4, lane + 1));
                    check(ConveyorMotion.serviceBearing(origin + step - 16, lane));
                    points++;
                }
                check(points == 1);
            }
        }
        check(ConveyorMotion.laidFlat(14, 2.1, 12)); // iron and steel plates
        check(ConveyorMotion.laidFlat(.875, .13125, .75));
        check(ConveyorMotion.laidFlat(14.5, 7, 13)); // load specimen
        check(ConveyorMotion.laidFlat(14, 8.3, 10.5)); // induction specimen
        check(ConveyorMotion.laidFlat(14, 12, 14)); // machine casing
        check(!ConveyorMotion.laidFlat(14, 14, 1.6)); // fixed quartz substrate
        check(ConveyorMotion.laidFlat(4, 4, 16));
        check(ConveyorMotion.laidFlat(.25, .25, 1));
        check(!ConveyorMotion.laidFlat(4, 16, 4));
        check(!ConveyorMotion.laidFlat(12, 12, 1)); // generated ingot sprite
        check(!ConveyorMotion.laidFlat(16, 16, 16));
        check(!ConveyorMotion.laidFlat(0, 0, 0));
        for (boolean hub : new boolean[]{false, true}) {
            float prior = ConveyorMotion.setDown(0, hub);
            check(prior == 4F / 16);
            for (int i = 1; i <= 512; i++) {
                float p = ConveyorMotion.setDown(i / 512F, hub);
                check(p > prior && p - prior <= 1F / 512);
                if (i == 1 || i == 512 && hub) check(p - prior < 1e-5F);
                prior = p;
            }
            check(prior == (hub ? .5F : 1F));
        }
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
            checkRampAtCorner(r);
            float stop = ConveyorMotion.terminal(r);
            check(stop >= .5 && 1 - stop > r);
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

    private static void dockedTurn() {
        for (float z : new float[]{.04F, .16F, 6.75F / 32}) {
            float previous = ConveyorMotion.cornerOffset(.5F);
            for (int i = 0; i <= 128; ++i) {
                float t = ConveyorMotion.squareUp(.5F + i / 256F);
                float in = ConveyorMotion.cornerOffset(t);
                float out = ConveyorMotion.cornerOffset(1 - t);
                float dock = ConveyorMotion.dockOffset(in, out, z);
                float sin = 1 - 2 * in, cos = 1 - 2 * out;
                check(dock >= previous && dock <= out + 1e-6F);
                check(dock + z * sin + 6.75F / 32 * cos <= .47F);
                check(dock + .156F * sin + .223F * cos <= .47F);
                check(dock + .124F * sin + .246F * cos <= .47F);
                previous = dock;
            }
            check(previous == ConveyorMotion.terminal(z) - .5F);
        }
    }

    private static void checkRampAtCorner(float radius) {
        for (int i = 0; i <= 128; i++) {
            float phase = i / 256F;
            float d = .5F - ConveyorMotion.cornerOffset(phase);
            float cross = .5F - ConveyorMotion.cornerOffset(1F - phase);
            check(Math.abs(d * d + cross * cross - .25F) < 1e-6F);
            check(Math.abs(d - .5 * Math.sin(phase * Math.PI / 2)) < 1e-6);
            if (d >= radius) continue;
            // The underside must touch the deck at least once, never pass through
            // it. Check the bend both as the receiver and as the sending track.
            for (int grade = -1; grade <= 1; grade += 2) {
                float tilt = ConveyorMotion.edge(radius, d, 0, grade);
                float lift = ConveyorMotion.rise(radius, d, 0, grade, tilt);
                float extent = radius / (float) Math.sqrt(1 + tilt * tilt);
                float inner = lift - tilt * extent;
                float lip = lift + tilt * Math.min(d, extent);
                float outer = lift + tilt * extent - Math.max(0, extent - d) * grade;
                check(Math.abs(Math.min(inner, Math.min(lip, outer))) < 1e-6F);
                check(ConveyorMotion.edge(radius, d, 0, -grade) == -tilt);
                // The previous linear proxy would already have levelled the part.
                if (phase >= radius && d < radius - 1e-4F) check(Math.abs(tilt) > 0);
            }
        }
    }

    private static void dieTransfer() {
        for (boolean hub : new boolean[]{false, true}) {
            check(ConveyorMotion.discharge(0, hub) == -.5F);
            check(ConveyorMotion.discharge(1, hub) == (hub ? .5F : 1F));
            for (int axis : new int[]{12, 14}) {
                float last = -.5F, previousLift = 0;
                for (int i = 0; i <= 1024; i++) {
                    float phase = i / 1024F;
                    float offset = ConveyorMotion.discharge(phase, hub);
                    check(offset >= last && offset <= (hub ? .5F : 1F));
                    float scale = .4F + .16F * Math.max(0, -2 * offset);
                    float radius = scale * axis / 32F;
                    float rise = ConveyorMotion.ejectLift(offset, radius);
                    check(rise >= previousLift && rise <= ConveyorMotion.DECK - ConveyorMotion.DIE + 1e-6F);
                    if (offset + radius >= 0) check(ConveyorMotion.DIE + rise == ConveyorMotion.DECK);
                    float rest = ConveyorMotion.ejectReturn(offset);
                    check(rest >= 0 && rest <= 1);
                    if (offset < 0) check(rest == 1);
                    if (offset >= .25F) check(rest == 0);
                    last = offset;
                    previousLift = rise;
                }
            }
        }
    }

    private static void trialRoute() {
        // The new run straddles a paid fast belt. Try it at tick zero and
        // after 2^33 live ticks, including both ends of every joint.
        for (int count = 2; count <= 128; count++) {
            int[] edges = new int[count + 1];
            for (int i = 0; i < count; ++i) edges[i + 1] = edges[i] + (i % 3 == 1 ? 4 : 8);
            int total = edges[count], period = Math.min(96, total + 3);
            long old = (1L << 33) / period * period;
            for (int i = 0; i < count; ++i) {
                long start = old + edges[i];
                check(ConveyorMotion.trial(start - 1, .95F, edges[i], edges[i + 1], total) < 0);
                check(ConveyorMotion.trial(start, 0, edges[i], edges[i + 1], total) == 0);
                check(ConveyorMotion.trial(start, .5F, edges[i], edges[i + 1], total) == (i % 3 == 1 ? .125F : .0625F));
                check(ConveyorMotion.trial(old + edges[i + 1] - 1, 1, edges[i], edges[i + 1], total) == 1);
                check(ConveyorMotion.trial(old + edges[i + 1], 0, edges[i], edges[i + 1], total) < 0);
            }
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
