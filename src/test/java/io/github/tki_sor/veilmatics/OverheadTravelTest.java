package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
import io.github.tki_sor.veilmatics.simulation.CraneTour;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel.Phase;

/// Replay the mechanical drawing as a player sees it. Compare travel and
/// energy against the span formula, not a second implementation of the clock.
public final class OverheadTravelTest {
    private OverheadTravelTest() {}

    public static void main(String[] args) {
        orders();
        for (int span = 1; span <= OverheadTravel.MAX_SPAN; span++) roundTrip(span);
        for (int i : new int[]{-1, 0, OverheadTravel.MAX_SPAN + 1}) {
            try {
                OverheadTravel.pick(i);
                throw new AssertionError("accepted span " + i);
            } catch (IllegalArgumentException expected) {}
        }
    }

    private static void close(float value, float expected) {
        if (Math.abs(value - expected) > .00001F || !Float.isFinite(value)) {
            throw new AssertionError(value + " != " + expected);
        }
    }

    private static void roundTrip(int span) {
        var flight = OverheadTravel.HOME;
        int paid = 0;
        int moves = 0;
        do {
            var previous = flight;
            paid += flight.nextCost();
            flight = moves == 0 ? OverheadTravel.pick(span) : flight.advance();
            close(previous.reach(1), flight.reach(0));
            close(previous.lowered(1), flight.lowered(0));
            close(flight.reach(-1), flight.reach(0));
            close(flight.reach(2), flight.reach(1));
            if (flight.signal() < 0 || flight.signal() > 15) throw new AssertionError(flight);
            if (flight.loaded() != (moves <= span + 1)) throw new AssertionError(flight);
            if (flight.phase() == Phase.OPEN && (moves != span + 2 || paid != 500 * (span + 1)
                    || flight.signal() != 15)) throw new AssertionError(flight);
            float x = flight.reach(0);
            for (int sample = 1; sample <= 128; sample++) {
                float u = sample / 128F;
                float next = flight.reach(u);
                float height = flight.lowered(u);
                if (next < 0 || next > span || height < 0 || height > 1) throw new AssertionError(flight);
                if (flight.phase() == Phase.BACK ? next > x : next < x) throw new AssertionError(flight);
                if (height != 0 && next != 0 && next != span) throw new AssertionError(flight);
                x = next;
            }
            if (++moves > 3 * OverheadTravel.MAX_SPAN) throw new AssertionError("did not return");
        } while (flight.phase() != Phase.HOME);
        if (paid != 600 * span + 500 || (moves - 1) * 10 != (2 * span + 4) * 10)
            throw new AssertionError("travelled " + moves + " moves; " + paid + " J");
    }

    private static void orders() {
        var reference = new CraneTour(4, 2, 0, false);
        if (reference.energyJ() != 8_700 || reference.ticks() != 400)
            throw new AssertionError("Mechanical test and book use different dispatch clocks");
        for (int a = 1; a <= 10; a++) for (int b = 1; b <= 10; b++) {
            for (int mask = 0; mask < 4; mask++) for (boolean bypass : new boolean[]{false, true}) {
                var tour = new CraneTour(a, b, mask, bypass);
                int near = bypass || (mask & 1) != 0 ? 0 : Math.min(8, a - 1);
                int far = bypass || (mask & 2) != 0 ? 0 : Math.min(8 - near, b);
                int spent = 0, pulses = 0;
                for (int i = 0; i < tour.size(); i++) {
                    var frame = tour.beat(i);
                    int heldCopper = frame.iron() ? 0 : frame.onHook();
                    if (frame.near() + frame.far() + frame.sourceCopper() + frame.tailCopper() + heldCopper != 9
                            || frame.sourceIron() + frame.tailIron() + frame.onHook() - heldCopper != 2
                            || frame.travel().loaded() != (frame.onHook() > 0))
                        throw new AssertionError("Broken lot in the air");
                    if (frame.punched(2) || frame.punched(4)) pulses++;
                    spent += frame.workJ();
                    if (spent != frame.paidJ()) throw new AssertionError("Meter drift");
                }
                var end = tour.beat(tour.size() - 1);
                int total = (near > 0 ? 1_700 : 0) + (far > 0 ? 2_900 : 0) + (bypass ? 8_200 : 4_100);
                if (end.near() != 1 + near || end.far() != far || end.tailCopper() != (bypass ? 8 : 0)
                        || end.tailIron() != 2 || total != spent || pulses != Integer.signum(near) + Integer.signum(far))
                    throw new AssertionError("Unexpected destination");
            }
        }
    }
}
