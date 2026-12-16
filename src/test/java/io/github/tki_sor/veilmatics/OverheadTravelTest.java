package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel.Phase;

/// Replay the mechanical drawing as a player sees it. Compare travel and
/// energy against the span formula, not a second implementation of the clock.
public final class OverheadTravelTest {
    private OverheadTravelTest() {}

    public static void main(String[] args) {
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
}
