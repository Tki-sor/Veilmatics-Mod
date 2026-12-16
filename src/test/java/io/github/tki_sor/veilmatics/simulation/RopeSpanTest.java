package io.github.tki_sor.veilmatics.simulation;

/// Independent swept-volume check over every permitted direction and grade.
public final class RopeSpanTest {
    private RopeSpanTest() {}

    public static void main(String[] args) {
        int profiles = 0;
        for (int run = 1; run <= RopeSpan.MAX_RUN + 1; run++) {
            for (int rise = -26; rise <= 26; rise++) {
                boolean fits = run >= 2 && run <= 32 && Math.abs(rise) + 2 <= run && Math.abs(rise) <= 24;
                if (fits != RopeSpan.fits(run, rise)) throw new AssertionError("reach");
                if (!fits) continue;
                profiles++;
                var span = new RopeSpan(run, rise);
                var back = span.reverse();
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
}
