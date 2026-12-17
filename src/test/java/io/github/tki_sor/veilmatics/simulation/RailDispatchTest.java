package io.github.tki_sor.veilmatics.simulation;

/// Exhaust every yard dial, bay and timer against an inventory-by-slot model.
final class RailDispatchTest {
    private RailDispatchTest() {}

    private static void tandem() {
        int[] stock = {0, 4, 8, 16, 24, 32, 48, 64};
        for (int copper : stock) for (int iron : stock) for (int stop = 0; stop <= 5; stop++)
            for (boolean load : new boolean[]{true, false}) {
                var q = new TandemBill(load, copper, iron, stop);
                int floor = stop == 0 ? 0 : 4 << stop;
                int west = load ? Math.max(0, Math.min(16, copper - floor))
                        : floor == 0 ? 24 : Math.clamp(floor - copper, 0, 24);
                int east = Math.max(0, Math.min(16, iron - floor));
                int lifts = (west+7)/8 + (east+7)/8;
                if (q.pieces(false) != west || q.pieces(true) != east ||
                        q.joules() != (lifts == 0 ? 0 : 250 * (lifts+1)) ||
                        q.dwell() != (lifts == 0 ? 0 : 1+10*((Math.max(west, east)+7)/8)))
                    throw new AssertionError("Arithmetic: " + q);
                for (int i = -1; i <= q.dwell() * 10 + 1; i++) {
                    double tick = i / 10.;
                    for (boolean side : new boolean[]{true, false}) {
                        int inClaw = q.inGrip(side, tick);
                        int sum = q.depot(side, tick) + q.aboard(side, tick) + inClaw;
                        if (sum != (side ? iron : copper + (load ? 0 : 24))
                                || inClaw < 0 || inClaw > 8 || q.held(side, tick) && !q.moving(side, tick)
                                || tick >= q.dwell() && q.settled(side, tick) != q.pieces(side))
                            throw new AssertionError("Double handling: " + q + " / " + tick);
                    }
                }
            }
    }

    static void check() {
        tandem();
        for (int dial = 1; dial <= 10; dial++) for (int open : new int[]{1, 9, 27, 54})
            for (int ticks = 10; ticks <= 150; ticks += 10) for (boolean cases : new boolean[]{true, false}) {
                var test = new RailDispatch(dial, open, ticks, cases);
                int load = 0, landed = 0, bill = 0;
                for (int cell = 0; cell < 27 && load < test.order(); cell++) {
                    int size = Math.min(cases ? 1 : 64, test.order() - load);
                    load += size;
                    bill += 250 * ((size + 7) / 8);
                }
                int travel = 0;
                if (load == test.order()) {
                    bill += 250;
                    travel++;
                    for (int cell = 0; cell < open && landed < load; cell++) {
                        int size = Math.min(cases ? 1 : 64, load - landed);
                        landed += size;
                        bill += 250 * ((size + 7) / 8);
                    }
                    if (landed == load) {
                        travel++;
                        bill += 250;
                    }
                }
                if (test.joules() != bill || test.sent() != load || test.delivered() != landed
                        || test.elapsed() != bill / 25 + travel * ticks)
                    throw new AssertionError("Mismatched rail account: " + test);
                int moved = 0, delivered = 0, paid = 0;
                for (int tick = 0; tick <= test.cycle(); tick++) {
                    var frame = test.sample(tick / (double) test.cycle());
                    int n = frame.onBoard() + frame.delivered();
                    int work = frame.joules() - paid;
                    if (n < moved || n > load || frame.delivered() < delivered || frame.delivered() > n
                            || work != 0 && work != 250 || frame.travel() < 0 || frame.travel() > 1
                            || work == 0 && (n != moved || delivered != frame.delivered())
                            || frame.travel() > 0 && frame.travel() < 1
                                && (n != load || delivered != 0 && delivered != load))
                        throw new AssertionError(test + " paper mismatch: " + frame);
                    moved = n;
                    delivered = frame.delivered();
                    paid = frame.joules();
                }
                if (moved != load || delivered != landed || paid != bill)
                    throw new AssertionError("Stale end state: " + test);
            }
    }
}
