package io.github.tki_sor.veilmatics.simulation;

/// Independent swept-volume check over every permitted direction and grade.
public final class RopeSpanTest {
    private RopeSpanTest() {}

    public static void main(String[] args) {
        RailDispatchTest.check();
        RopeRigTest.check();
        int profiles = 0;
        for (int run = 1; run <= RopeSpan.MAX_RUN + 1; run++) {
            for (int rise = -26; rise <= 26; rise++) {
                boolean fits = run >= 2 && run <= 32 && Math.abs(rise) + 2 <= run && Math.abs(rise) <= 24;
                if (fits != RopeSpan.fits(run, rise)) throw new AssertionError("reach");
                if (!fits) continue;
                profiles++;
                var span = new RopeSpan(run, rise);
                var back = span.reverse();
                for (int near = 0; near <= RopeSpan.MAX_MAST; near++) {
                    for (int far = 0; far <= RopeSpan.MAX_MAST; far++) {
                        var tower = new RopeSpan(run, rise, near, far);
                        if (!tower.reverses(tower.reverse()) || tower.reverses(null)
                                || tower.reverses(back) != (near == 0 && far == 0)
                                || tower.reverses(tower) != (rise == 0 && near == far)
                                || tower.reverses(new RopeSpan(run, -rise, 0, 0, true)))
                            throw new AssertionError("terminal pair " + tower);
                        var order = new RopeRun(tower, 16, 1, true);
                        var next = order.nextMast(false);
                        var right = order.nextMast(true);
                        if (next.baseRise() != tower.baseRise() || next.far() != far
                                || right.baseRise() != tower.baseRise() || right.near() != near)
                            throw new AssertionError("guide moved a warehouse");
                        var before = order.sample(0);
                        var mid = order.sample(.5);
                        var after = order.sample(1);
                        if (before.frontDrop() != near || before.rearDrop() != far
                                || mid.frontDrop() != far || mid.rearDrop() != near
                                || after.frontDrop() != near || after.rearDrop() != far
                                || after.spentJ() != order.joules())
                            throw new AssertionError("paired docks");
                    }
                }
                for (int load : new int[]{1, 4, 8, 16, 32, 64}) {
                    checkRun(span, load, 16, true);
                    checkRun(span, load, 16, false);
                }
                if (span.strokes() != back.strokes()) throw new AssertionError("asynchronous drums");
                for (int column = 1; column < run; column++) {
                    int lo = span.floor(column);
                    int hi = span.ceiling(column);
                    if (lo > hi || hi - lo > 3) throw new AssertionError("wasteful path scan");
                    for (int j = -48; j <= 48; j++) {
                        double d = column + j / 64.0;
                        double y = span.height(d);
                        if (Math.abs(y - back.height(run - d) - rise) > 1E-10) throw new AssertionError("reverse sag");
                        if (y - 11d/16 < lo || y + .72/16 >= hi + 1) throw new AssertionError("crossing obstruction");
                    }
                }
                for (int a : new int[] { 0, 1, 7, 16, 64 }) for (int b : new int[] { 0, 1, 7, 16, 64 }) {
                    int bill = span.energyJ(a, b);
                    if (bill != back.energyJ(b, a) || bill <= 0) throw new AssertionError("different ends pay twice");
                    int settled = 0;
                    for (int stroke = 0; stroke < span.strokes(); stroke++) {
                        int k = span.nextCost(bill, stroke);
                        if (k <= 0 || k > 4_000) throw new AssertionError("unreachable power tier");
                        settled += k;
                        if (Math.abs(span.distance(stroke) + span.distance(span.strokes()-stroke) - run) > 1E-8)
                            throw new AssertionError("counterstroke");
                    }
                    if (settled != bill) throw new AssertionError("rounded power");
                    if (a > 0 && b > 0 && bill >= span.energyJ(a, 0) + span.energyJ(0, b))
                        throw new AssertionError("no benefit from sharing");
                }
            }
        }
        System.out.println("Ropeway: " + profiles + " reciprocal spans, joint and independent loads");
    }

    private static void checkRun(RopeSpan span, int forward, int back, boolean separate) {
        RopeRun line = new RopeRun(span, forward, back, separate);
        int n = span.strokes();
        int end = separate ? n * 2 + 1 : n;
        if (line.arrivalTicks() != end * 10 || line.savedJ() <= 0)
            throw new AssertionError("wrong turn");
        int spent = 0;
        for (int i = 0; i <= end; i++) {
            if (i < n) spent += span.nextCost(span.energyJ(forward, separate ? 0 : back), i);
            if (i > n && i < end) spent += span.nextCost(span.energyJ(0, back), i - n - 1);
            var flight = line.sample((i + .25) / end);
            boolean a = i < n;
            boolean b = separate ? i > n && i < end : a;
            if (a != flight.firstLoaded() || b != flight.secondLoaded() || flight.docked() != (!a && !b)
                    || flight.spentJ() != spent || flight.outward() < 0 || flight.outward() > span.run())
                throw new AssertionError("unpaid or missing car at " + i);
        }
        if (spent != line.joules() || line.sample(1).spentJ() != spent)
            throw new AssertionError("terminal hold changed the bill");
    }
}
