package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
import io.github.tki_sor.veilmatics.simulation.CraneTour;
import io.github.tki_sor.veilmatics.simulation.HoistRun;
import io.github.tki_sor.veilmatics.simulation.PrismFlight;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel.Phase;

/// Replay the mechanical drawing as a player sees it. Compare travel and
/// energy against the span formula, not a second implementation of the clock.
public final class OverheadTravelTest {
    private OverheadTravelTest() {}

    public static void main(String[] args) {
        checkCutaway();
        orders();
        opticalRoutes();
        for (int span = 1; span <= OverheadTravel.MAX_SPAN; span++) {
            roundTrip(span);
            for (int origin = 1; origin < span; origin++) {
                collectAt(origin, span, true);
                collectAt(origin, span, false);
            }
        }
        for (int i : new int[]{-1, 0, OverheadTravel.MAX_SPAN + 1}) {
            try {
                OverheadTravel.pick(i);
                throw new AssertionError("accepted span " + i);
            } catch (IllegalArgumentException expected) {}
        }
    }

    /// Keep packed directions, world positions, JEI, and shipping prices in step.
    private static void opticalRoutes() {
        for (int face = 0; face < 6; face++) {
            for (int blocks = 1; blocks <= 16; blocks++) {
                var straight = PrismFlight.EMPTY.extend(face, blocks);
                trace(straight, blocks, 0);
                final int ray = face;
                invalid(() -> straight.extend(ray ^ 1, 3));
                for (int bend = 0; bend < 6; bend++) {
                    if (bend / 2 == face / 2) continue;
                    var stair = straight.extend(bend, 1);
                    trace(stair, blocks + 1, 1);
                    for (int out = 0; out < 6; out++) {
                        if (out / 2 == bend / 2) continue;
                        var folded = stair.extend(out, 15);
                        trace(folded, blocks + 16, 2);
                        for (int last = 0; last < 6; last++) {
                            if (last / 2 == out / 2) continue;
                            var route = folded.extend(last, 16);
                            trace(route, blocks + 32, 3);
                            if (route.face(0) != face || route.face(1) != bend || route.face(2) != out
                                    || route.face(3) != last || route.span(0) != blocks || route.span(1) != 1
                                    || route.span(2) != 15 || route.span(3) != 16)
                                throw new AssertionError("lost turns " + route);
                        }
                    }
                }
            }
        }
        invalid(() -> new PrismFlight(0x030005));
        invalid(() -> new PrismFlight(0x0701));
        invalid(() -> new PrismFlight(0x0081));
        invalid(() -> PrismFlight.EMPTY.extend(0, 17));
        invalid(() -> PrismFlight.EMPTY.extend(1, -1));
        invalid(() -> PrismFlight.EMPTY.extend(2, 16).extend(1, 16).extend(5, 16).extend(0, 1));
        invalid(() -> PrismFlight.EMPTY.extend(2, 2).extend(1, 1).extend(5, 1).extend(0, 2).extend(4, 1));
    }

    private static void trace(PrismFlight path, int length, int corners) {
        int ticks = 8 + 2 * length + corners * 4;
        if (path.distance() != length || path.ticks() != ticks || path.turns() != corners
                || path.legs() != corners + 1 || path.joules(8) != 900 + length * 100 + corners * 350
                || path.joules(64) != path.joules(8) + 2800 || !path.equals(new PrismFlight(path.code())))
            throw new AssertionError(path);
        int segment = 0, covered = 0, arrive = 4;
        for (int frame = -6; frame <= ticks * 2 + 4; frame++) {
            float time = frame * .5F;
            if (segment < corners && time > arrive + 2 * path.span(segment)) {
                covered += path.span(segment);
                arrive = 4 + 2 * covered + 4 * ++segment;
            }
            float x = Math.clamp((time - arrive) * .5F, 0, path.span(segment));
            close(path.distanceAt(time), covered + x);
        }
    }

    private static void invalid(Runnable operation) {
        try {
            operation.run();
            throw new AssertionError("illegal optical path");
        } catch (IllegalArgumentException expected) {}
    }

    private static void close(float value, float expected) {
        if (Math.abs(value - expected) > .00001F || !Float.isFinite(value)) {
            throw new AssertionError(value + " != " + expected);
        }
    }

    /// A pickup starts and ends on an actual rail, with a second brake
    /// before closing the tongs. Never interpolate from the motor on reload.
    private static void collectAt(int origin, int span, boolean cancel) {
        int paid = 0;
        var car = OverheadTravel.approach(origin);
        int passes = 0;
        while (car.phase() != Phase.HOME) {
            if (++passes > 40) throw new AssertionError("runaway " + car);
            var prior = car;
            if (prior.phase() == Phase.DESCEND) {
                if (!cancel) paid += prior.nextCost();
                car = cancel ? prior.cancel() : prior.collect(span);
            } else {
                paid += prior.nextCost();
                car = prior.advance();
            }
            close(prior.reach(1), car.reach(0));
            close(prior.lowered(1), car.lowered(0));
            close(prior.grip(1), car.grip(0));
            if (cancel && car.loaded()) throw new AssertionError("empty return carries a lot");
            if (car.loaded() && car.reach(0) < origin) throw new AssertionError("pickup moved backwards");
            for (int frame = 0; frame <= 64; frame++) {
                float u = frame / 64F;
                float x = car.reach(u);
                if (x < 0 || x > span || x != car.column() && car.lowered(u) > 0)
                    throw new AssertionError(car + " moving with a lowered sling");
            }
        }
        int cost = cancel ? 200 * origin : 100 * (origin + span) + 500 * (span - origin + 1);
        if (paid != cost) throw new AssertionError("wanted " + cost + " got " + paid);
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
            close(previous.grip(1), flight.grip(0));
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
                float grip = flight.grip(u);
                if (grip < 0 || grip > 1 || height != 1 && grip != (flight.loaded() ? 1 : 0))
                    throw new AssertionError("moving with unlatched jaws: " + flight);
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

    private static void checkCutaway() {
        int count = 0;
        for (int in = 2; in <= 5; in++) for (int out = 2; out <= 5; out++) {
            for (var held : new boolean[]{false, true}) {
                var run = new HoistRun(in, out, held);
                // Independent tick accounting. A pre-armed motor idles its
                // open jaws, approaches by two rails, then lowers to the tray.
                int pickup = (in + 2) * 10;
                int received = pickup + ((in - 1) + 4 + (out - 1)) * 10 + (held ? 60 : 0);
                int total = received + ((out - 1) + 6 + 1) * 10;
                if (pickup != run.pickupTick() || received != run.arrivalTick() || total != run.ticks())
                    throw new AssertionError("receipt time " + in + "/" + out);
                int grid = 0, wait = 0, elapsed = 0;
                for (int beat = 0; beat < run.size(); beat++, elapsed += 10) {
                    var frame = run.beat(beat);
                    grid += frame.drawnJ();
                    if (frame.usedJ() != grid - (beat == 0 ? 100 : 0)) throw new AssertionError("credit");
                    var owner = elapsed < pickup ? HoistRun.Owner.SOURCE
                            : elapsed < received ? HoistRun.Owner.HOOK : HoistRun.Owner.RECEIVER;
                    if (frame.owner() != owner || frame.car().loaded() != (owner == HoistRun.Owner.HOOK))
                        throw new AssertionError("handoff");
                    if (frame.waiting()) {
                        wait += 10;
                        if (frame.drawnJ() != 0 || frame.vertical(0) != frame.vertical(1)
                                || frame.vertical(.5F) != 9.25F + (out - 2) * 16 || frame.grip(.5F) != 1)
                            throw new AssertionError("waiting");
                    }
                    var next = run.beat((beat + 1) % run.size());
                    if (frame.vertical(1) != next.vertical(0) || frame.grip(1) != next.grip(0)
                            || frame.car().reach(1) != next.car().reach(0))
                        throw new AssertionError("jump on " + frame);
                    count++;
                }
                if (grid != 100 * (6 + out) + 500 * (3 + in) || grid != run.energyJ() || wait != (held ? 60 : 0))
                    throw new AssertionError("work " + grid + " at " + in + "/" + out);
            }
        }
        System.out.println("Checked " + count + " consecutive deep-hook intervals and all transaction boundaries");
    }
}
