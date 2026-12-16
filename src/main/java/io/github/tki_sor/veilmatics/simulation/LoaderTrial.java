package io.github.tki_sor.veilmatics.simulation;

import java.util.Arrays;

/// The source feeds 19 pieces through one rope span. The feed belt offers
/// a piece on each belt beat, then the drive polls both tables. The receiver
/// drains into a clear belt. These are scheduled openings, not an advertised
/// throughput for an arbitrary factory with unknown update phase or power.
public final class LoaderTrial {
    public static final int ORDER = 19;
    public static final RopeSpan SPAN = new RopeSpan(8, 0);
    public static final int HOLD = 4 * RopeSpan.PERIOD;

    public record Point(int tick, int source, int table, int basket, int dock, int delivered,
                        int trips, int joules, int launch, int release, int lastInput, int handedOff) {
        public boolean blocked() { return release > tick; }
        public boolean ended() { return delivered == ORDER; }
        public boolean partial(int limit) { return source == 0 && table > 0 && table < limit; }
        public int quietLeft(int limit) {
            return partial(limit) ? Math.max(0, lastInput + CableFeed.QUIET_TICKS - tick) : 0;
        }
        public double position(double subtick) {
            if (basket == 0) return 0;
            return SPAN.distance((tick - launch + subtick) / RopeSpan.PERIOD);
        }
    }

    private final Point[] tape;
    private final int limit;
    private final int finalLaunch;
    private final int beat;
    private final int heldAt;
    private final int[] launches;
    private final int[] releases;

    public LoaderTrial(int setting, boolean fast, boolean closed) {
        limit = CableFeed.batch(setting);
        beat = BeltTransfer.stepTicks(fast);
        final int strokes = SPAN.strokes();
        int transit = strokes * RopeSpan.PERIOD;
        int runs = Math.ceilDiv(ORDER, limit);
        launches = new int[runs];
        releases = new int[runs];
        // Even a fully serial feed, trip and drain must finish within this bound.
        int bound = ORDER * (2 * beat + transit + 3 * RopeSpan.PERIOD) + HOLD + CableFeed.QUIET_TICKS;
        Point[] points = new Point[bound + 1];
        int source = ORDER, table = 0, flying = 0, dock = 0, delivered = 0;
        int launch = 0, delayUntil = 0, lastInput = 0, outputAt = 0, handoff = -1;
        int trips = 0, joules = 0, bill = 0, hold = -1;
        for (int tick = 0; tick <= bound; tick++) {
            if (source > 0 && table < limit && tick > 0 && tick % beat == 0) {
                source--;
                table++;
                lastInput = tick;
            }
            if (dock > 0 && tick >= outputAt) {
                delivered++;
                handoff = tick;
                dock--;
                outputAt = tick + beat;
            }
            if (tick % RopeSpan.PERIOD == 0) {
                if (flying == 0 && dock == 0 && table > 0
                        && tick - lastInput >= CableFeed.delay(false, table, limit)) {
                    flying = table;
                    table = 0;
                    launch = launches[trips++] = tick;
                    bill = SPAN.energyJ(flying, 0);
                }
                if (flying > 0) {
                    int paid = (tick - launch) / RopeSpan.PERIOD;
                    if (paid < strokes) joules += SPAN.nextCost(bill, paid);
                    else {
                        // Energize the receiver after departure. A refused
                        // basket stays upstairs, with no second debit.
                        if (closed && trips == 1 && hold < 0) {
                            hold = tick;
                            delayUntil = tick + HOLD;
                        }
                        if (tick >= delayUntil) {
                            releases[trips - 1] = tick;
                            dock = flying;
                            flying = 0;
                            outputAt = tick + CableFeed.FEED_TICKS;
                        }
                    }
                }
            }
            points[tick] = new Point(tick, source, table, flying, dock, delivered,
                    trips, joules, launch, delayUntil, lastInput, handoff);
            if (delivered == ORDER) {
                tape = Arrays.copyOf(points, tick + 1);
                finalLaunch = launch;
                heldAt = hold;
                return;
            }
        }
        throw new IllegalStateException("Unfinished loader trial");
    }

    public int ticks() { return tape.length - 1; }
    public int limit() { return limit; }
    public int beat() { return beat; }
    public int trips() { return launches.length; }
    public int launchAt(int trip) { return launches[trip]; }
    public int unloadAt(int trip) { return releases[trip]; }
    public int lastLaunch() { return finalLaunch; }
    public int heldAt() { return heldAt; }
    public int joules() { return tape[ticks()].joules(); }
    public Point point(int tick) { return tape[Math.clamp(tick, 0, ticks())]; }
    public Point at(double phase) { return point((int) (Math.clamp(phase, 0, 1) * ticks() + 1e-4)); }
}
