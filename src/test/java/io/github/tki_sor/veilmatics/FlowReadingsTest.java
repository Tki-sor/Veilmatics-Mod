package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.CircuitTrace;
import io.github.tki_sor.veilmatics.simulation.FlowReadings;
import io.github.tki_sor.veilmatics.simulation.GlassTransit;
import io.github.tki_sor.veilmatics.simulation.TransferPath;
import java.util.LinkedHashMap;
import java.util.Random;

/// Run without the game: terminal split sums, map boundaries and asynchronous delivery timing.
public final class FlowReadingsTest {
    private FlowReadingsTest() {}

    public static void main(String[] args) {
        glass();
        turnaround();
        io.github.tki_sor.veilmatics.simulation.GlassMotionTest.run();
        branchMeter();
        capabilityMeter();
        denseFloor();
        coverage();
        int mapped = 0;
        for (int x = -31; x <= 31; x++) for (int y = -16; y < 16; y++)
            for (int z = -31; z <= 31; z++) for (int side = 0; side < 6; side++) {
                boolean hot = ((x + y + z) & 1) == 0;
                int a = FlowReadings.address(x, y, z, side, hot);
                boolean valid = x*x + y*y + z*z <= 900;
                expect(valid == FlowReadings.valid(a));
                if (!valid) continue;
                long event = FlowReadings.measured(a, 72_000);
                int decoded = FlowReadings.route(event);
                expect(CircuitTrace.dx(decoded) == x && CircuitTrace.dy(decoded) == y && CircuitTrace.dz(decoded) == z);
                expect(CircuitTrace.direction(decoded) == side && FlowReadings.hot(decoded) == hot);
                expect(FlowReadings.amount(event) == 72_000);
                mapped++;
            }
        expect(!FlowReadings.valid(1 << 21) && !FlowReadings.valid(-1));
        var meter = new FlowReadings.Batch();
        int main = FlowReadings.address(0, 0, 0, 0, false);
        int hot = FlowReadings.address(0, 0, 0, 0, true);
        int bend = FlowReadings.address(0, 0, 0, 3, false);
        meter.add(main, 333); meter.add(bend, 666); meter.add(main, 333); meter.add(hot, 1000); meter.add(main, 334);
        expect(meter.size() == 3 && FlowReadings.amount(meter.snapshot()[2]) == 1_000);
        expect(FlowReadings.amount(meter.snapshot()[0]) == 666 && FlowReadings.hot(FlowReadings.route(meter.snapshot()[1])));
        meter.clear();
        for (int x = -11; x <= 11; x++) for (int z = -10; z < 10; z++)
            meter.add(FlowReadings.address(x, 1, z, 0, false), 1000);
        expect(meter.size() == CircuitTrace.LIMIT && meter.clipped());
        meter.clear();
        expect(!meter.clipped());
        meter.add(main, Integer.MAX_VALUE); meter.add(main, 1);
        expect(meter.clipped());
        expect(FlowReadings.amount(meter.snapshot()[0]) == Integer.MAX_VALUE);

        var window = new FlowReadings.Window();
        var random = new Random(7310);
        var history = new int[10_000];
        for (int i=0;i<history.length;i++) {
            for (int j=0;j<random.nextInt(6);j++) {
                int n = random.nextInt(1001);
                history[i] += n;
                window.record(i, n);
            }
            int expected = 0;
            for (int j=Math.max(0,i-7);j<=i;j++) expected += history[j];
            expect(window.read(i) == expected);
        }
        expect(window.read(10_008) == 0);
        window.record(10_010, 1000);
        window.record(10_002, 999);
        expect(window.read(10_017) == 1000 && window.read(10_018) == 0);
        System.out.println(mapped + " directed addresses, 10,000 real-time windows, 25,000 coverage surveys, 1,024 direction histories and 128 crowded-floor sweeps passed");
    }


    private static void turnaround() {
        int a = FlowReadings.address(0, 0, 0, 5, false), b = FlowReadings.address(1, 0, 0, 4, false);
        var batch = new FlowReadings.Batch();
        var path = new TransferPath();
        batch.add(a, 150);
        batch.add(b, 500);
        batch.add(a, 100);
        long[] samples = batch.snapshot();
        // Last actual delivery wins, not the largest volume or the first seen direction.
        expect(samples.length == 2 && FlowReadings.route(samples[1]) == a);
        expect(FlowReadings.amount(samples[1]) == 250 && FlowReadings.amount(samples[0]) == 500);
        expect(!path.spans(0, 1) && path.vertices() == 0);
        path.add(0, 1);
        path.add(0, 2);
        path.add(3, 1);
        expect(path.spans(0, 1) && path.spans(1, 0) && !path.spans(1, 2));
        path.clear();
        expect(!path.spans(1, 0));

        var random = new Random(0x7524AC);
        var expected = new LinkedHashMap<Integer, Integer>(512, .75f, true);
        int[] routes = new int[CircuitTrace.LIMIT];
        for (int i = 0; i < routes.length; i++)
            routes[i] = FlowReadings.address(i % 16 - 8, 0, i / 16 - 12, i % 6, (i & 1) == 1);
        for (int pass = 0; pass < 1_024; pass++) {
            batch.clear();
            expected.clear();
            int n = pass % 2 == 0 ? routes.length : pass % 97 + 1;
            for (int i = 0; i < n * 5; i++) {
                int address = routes[i < n ? i : random.nextInt(n)];
                int amount = random.nextInt(1, 4097);
                batch.add(address, amount);
                expected.merge(address, amount, Integer::sum);
            }
            int cursor = 0;
            long[] vector = batch.snapshot();
            expect(!batch.clipped() && vector.length == n);
            for (var entry : expected.entrySet())
                expect(vector[cursor++] == FlowReadings.measured(entry.getKey(), entry.getValue()));
        }
    }

    private static int square(int route) {
        int x = CircuitTrace.dx(route), y = CircuitTrace.dy(route), z = CircuitTrace.dz(route);
        return x*x + y*y + z*z;
    }

    private static void denseFloor() {
        var random = new Random(76203);
        var batch = new FlowReadings.Batch();
        var expected = new LinkedHashMap<Integer, Integer>(2_048, .75f, true);
        for (int rep = 0; rep < 128; rep++) {
            int x0 = random.nextInt(-256, 257), z0 = random.nextInt(-256, 257);
            batch.clear(x0, z0);
            expected.clear();
            // Includes two sides of the shop that can see different chunks, mixed media,
            // and repeated deliveries while the outermost readings are being displaced.
            int size = 400 + random.nextInt(640);
            int[] choices = new int[size];
            for (int n = 0; n < size; n++) {
                int x = random.nextInt(-20, 21), z = random.nextInt(-20, 21), y = n % 7;
                boolean hot = n % 2 == 0;
                choices[n] = (n % 11 == 0) ? FlowReadings.tap(x, y, z, n % 3 == 0, hot)
                        : FlowReadings.address(x, y, z, n % 6, hot);
            }
            for (int n = 0; n < size * 3; n++) {
                int address = choices[n < size ? n : random.nextInt(size)];
                int amount = 1 + random.nextInt(1_300);
                batch.add(address, amount);
                expected.merge(address, amount, Integer::sum);
            }
            long[] sent = batch.snapshot();
            expect(batch.clipped() && sent.length == CircuitTrace.LIMIT);
            int far = 0;
            var kept = new java.util.HashSet<Integer>();
            for (long sample : sent) {
                int route = FlowReadings.route(sample);
                expect(kept.add(route));
                far = Math.max(far, square(route));
            }
            int partial = 0, at = 0;
            for (var e : expected.entrySet()) {
                int key = e.getKey();
                if (kept.contains(key)) {
                    expect(sent[at++] == FlowReadings.measured(key, e.getValue()));
                } else {
                    expect(square(key) >= far);
                    int dx = Math.floorDiv(x0 + CircuitTrace.dx(key), 16) - Math.floorDiv(x0, 16);
                    int dz = Math.floorDiv(z0 + CircuitTrace.dz(key), 16) - Math.floorDiv(z0, 16);
                    partial |= FlowReadings.Coverage.bit(dx, dz);
                }
            }
            expect(at == sent.length && partial != 0 && batch.completeChunks() == (FlowReadings.Coverage.ALL ^ partial));
        }

        // A full ring of distant pipe rows must not hide a late nearby tap.
        batch.clear(-8, -8);
        for (int z = -12; z <= 12; z++) for (int y = -8; y < 8; y++)
            batch.add(FlowReadings.address(21, y, z, 4, false), 250);
        int tap = FlowReadings.tap(0, 0, 0, false, false);
        batch.add(tap, 125);
        batch.add(tap, 375);
        expect(batch.snapshot()[CircuitTrace.LIMIT - 1] == FlowReadings.measured(tap, 500));
        var seen = new FlowReadings.Coverage();
        for (int n = 0; n < 8; n++) expect(seen.receipt(n, -8, 0, -8, batch.completeChunks()));
        expect(seen.complete(7, -8, 0, -8));
        expect(!seen.complete(7, 13, 0, 4));
        batch.clear();
        expect(batch.completeChunks() == FlowReadings.Coverage.ALL && batch.size() == 0);
    }

    private static void coverage() {
        int all = FlowReadings.Coverage.ALL;
        var seen = new FlowReadings.Coverage();
        for (int n = 1; n <= 8; n++) {
            expect(seen.receipt(n, -16, 70, 0, all));
            expect(seen.complete(n, -16, 70, 0) == (n == 8));
        }
        // Eight explicit zero-delivery receipts are proof; silence or a gap is not.
        expect(seen.slot(7) == 8 && seen.slot(9) == 8 && !seen.complete(seen.slot(10), -16, 70, 0));
        expect(!seen.receipt(8, -16, 70, 0, all) && !seen.receipt(7, 0, 0, 0, all));
        expect(seen.complete(8, 13, 70, 0) && !seen.complete(8, 14, 70, 0));
        expect(seen.complete(8, -16, 84, 0) && !seen.complete(8, -16, 85, 0));
        expect(seen.complete(8, -16, 55, 0) && !seen.complete(8, -16, 54, 0));
        for (int n = 10; n <= 17; n++) {
            expect(seen.receipt(n, -16, 70, 0, all));
            expect(seen.complete(n, -16, 70, 0) == (n == 17));
        }
        var removed = new FlowReadings.Window();
        removed.record(13, 750);
        seen.lost(removed, -16, 0);
        expect(seen.complete(17, -20, 70, -3));
        expect(!seen.complete(17, -16, 70, 0));
        for (int n = 18; n <= 21; n++) {
            expect(seen.receipt(n, -16, 70, 0, all));
            expect(seen.complete(n, -16, 70, 0) == (n == 21));
        }
        // A player walked out of range of the trunk. Another station stayed in reach.
        expect(seen.receipt(22, 14, 70, 0, all));
        expect(!seen.complete(22, -16, 70, 0) && seen.complete(22, 0, 70, 0));
        expect(seen.receipt(23, 14, 70, 0, 0));
        expect(!seen.complete(23, 0, 70, 0));
        seen.clear();
        expect(!seen.complete(23, 0, 70, 0));
        int withoutWest = all ^ FlowReadings.Coverage.bit(-1, 0);
        for (int n = 0; n < 8; n++) expect(seen.receipt(n, -16, 10, 3, withoutWest));
        expect(!seen.complete(7, -16, 10, 3) && seen.complete(7, -15, 10, 3));
        expect(!seen.receipt(8, 0, 0, 0, 1 << 26));

        // Compare the fast signed-distance and chunk test with a literal six-face survey,
        // including negative chunk boundaries and top/bottom address limits.
        var random = new Random(96321);
        int[][] offsets = {{0,0,0},{0,-1,0},{0,1,0},{0,0,-1},{0,0,1},{-1,0,0},{1,0,0}};
        for (int t = 0; t < 25_000; t++) {
            int cx = random.nextInt(4000) - 2000, cy = random.nextInt(310) - 50, cz = random.nextInt(4000) - 2000;
            int x = cx + random.nextInt(65) - 32, y = cy + random.nextInt(39) - 19, z = cz + random.nextInt(65) - 32;
            int mask = random.nextBoolean() ? all : random.nextInt() & all;
            seen.clear();
            for (int n = 0; n < 8; n++) expect(seen.receipt(n, cx, cy, cz, mask));
            boolean available = true;
            for (var d : offsets) {
                int px = x + d[0], py = y + d[1], pz = z + d[2];
                int address = FlowReadings.address(px - cx, py - cy, pz - cz, 0, false);
                int tx = Math.floorDiv(px, 16) - Math.floorDiv(cx, 16);
                int tz = Math.floorDiv(pz, 16) - Math.floorDiv(cz, 16);
                if (!FlowReadings.valid(address) || (mask & FlowReadings.Coverage.bit(tx, tz)) == 0) {
                    available = false;
                    break;
                }
            }
            expect(seen.complete(7, x, y, z) == available);
        }
    }

    private static void capabilityMeter() {
        int supply = FlowReadings.address(0, 1, 0, 4, false);
        int returnLine = FlowReadings.address(-1, 1, 0, 5, false);
        int feed = FlowReadings.tap(0, 1, 0, false, false);
        int draw = FlowReadings.tap(0, 1, 0, true, false);
        expect(FlowReadings.valid(feed) && CircuitTrace.direction(feed) == FlowReadings.TAP_IN);
        expect(FlowReadings.valid(draw) && CircuitTrace.direction(draw) == FlowReadings.TAP_OUT);
        expect(FlowReadings.hot(FlowReadings.tap(0, 1, 0, false, true)));
        expect(FlowReadings.tap(30, 0, 1, true, false) == -1);
        expect(FlowReadings.tap(0, -17, 0, true, true) == -1);
        expect(FlowReadings.address(0, 1, 0, 6, false) == -1); // still not a neighbour

        // Actual reversal sequence: inject 190 mB, draw 410, inject 230 in one bin.
        // The end pipe needs both local receipts; its one physical joint carries 420/410.
        var batch = new FlowReadings.Batch();
        var inlet = new FlowReadings.Window();
        var outlet = new FlowReadings.Window();
        var toStorage = new FlowReadings.Window();
        var fromStorage = new FlowReadings.Window();
        var root = new FlowReadings.Section();
        var ledger = new int[8];
        var random = new Random(830);
        for (int slot = 0; slot < 2_048; slot++) {
            batch.clear();
            int turn = slot & 7;
            int[] transactions = slot == 0 ? new int[]{190, -410, 230}
                    : random.ints(random.nextInt(11), -750, 751).toArray();
            ledger[turn] = 0;
            for (int q : transactions) {
                if (q == 0) continue;
                batch.add(q > 0 ? feed : draw, Math.abs(q));
                batch.add(q > 0 ? supply : returnLine, Math.abs(q));
                ledger[turn] += Math.abs(q);
            }
            for (long sample : batch.snapshot()) {
                int a = FlowReadings.route(sample);
                var window = a == feed ? inlet : a == draw ? outlet : a == supply ? toStorage : fromStorage;
                window.record(slot, FlowReadings.amount(sample));
            }
            root.begin(slot);
            root.include(inlet, true);
            root.include(outlet, false);
            root.include(fromStorage, true);
            root.include(toStorage, false);
            expect(root.volume() == java.util.Arrays.stream(ledger).sum());
            expect(root.received() == root.released());
            if (slot == 0) expect(root.volume() == 830);
        }
    }

    private static void branchMeter() {
        var trunk = new FlowReadings.Window();
        var spur = new FlowReadings.Window();
        var branch = new FlowReadings.Window();
        var reverse = new FlowReadings.Window();
        var meter = new FlowReadings.Section();
        trunk.record(47, 1_000);
        spur.record(47, 333);
        branch.record(47, 667);
        reverse.record(51, 250);
        meter.begin(51);
        meter.include(trunk, true);
        meter.include(spur, false);
        meter.include(branch, false);
        meter.include(reverse, false);
        expect(meter.volume() == 1_250 && meter.strip() == 0x3000A000);
        expect(meter.received() == 1_000 && meter.released() == 1_250);
        meter.begin(55);
        meter.include(trunk, true);
        meter.include(reverse, false);
        expect(meter.volume() == 250 && meter.strip() == 0x3000);
        expect(meter.received() == 0 && meter.released() == 250);
        meter.begin(59);
        meter.include(reverse, false);
        expect(meter.volume() == 0 && meter.strip() == 0);
        reverse.record(60, Integer.MAX_VALUE);
        meter.include(reverse, true);
        meter.include(reverse, true);
        expect(meter.volume() == Integer.MAX_VALUE && meter.strip() == 0xA0000000);
        expect(meter.received() == Integer.MAX_VALUE && meter.released() == 0);
        // Meter strips run left to right. Tiny positive samples must never disappear.
        for (int i = 0; i < 8; i++) trunk.record(60 + i, i == 0 ? 1 : 100 * (i + 1));
        meter.begin(67);
        meter.include(trunk, true);
        expect(meter.volume() == 3_501 && meter.strip() == 0x87654321);
        // A tank can refill and discharge via the same terminal within 10 ticks.
        // Do not apply the pipe's "one crossing" rule to its two accounts.
        var in = new FlowReadings.Window();
        var out = new FlowReadings.Window();
        for (int i = 0; i < 25; i++) {
            in.record(i, 250);
            out.record(i, 125);
            if (i % 2 == 0) in.record(i, 50);
            meter.begin(i);
            meter.include(in, true);
            meter.include(out, false);
            int n = Math.min(i + 1, 8);
            expect(meter.received() == n * 250 + (n + 1) / 2 * 50);
            expect(meter.released() == n * 125);
            expect(meter.volume() == meter.received());
        }
        meter.begin(32);
        meter.include(in, true);
        meter.include(out, false);
        expect(meter.received() == 0 && meter.released() == 0);
    }

    private static void glass() {
        for (int source = 0; source <= 6; source++) for (int branch = 1; branch <= 63; branch++) {
            int inlet = source == 6 ? 0 : 1 << source;
            if ((inlet & branch) != 0) continue;
            int arms = inlet | branch;
            int out = GlassTransit.route(source, branch | 64, false);
            int back = GlassTransit.route(source, branch | 128, true);
            expect(GlassTransit.arms(out) == arms && GlassTransit.arms(back) == arms);
            expect(GlassTransit.entering(out) == inlet && GlassTransit.entering(back) == branch);
            expect(GlassTransit.opposing(out) == 0 && GlassTransit.opposing(back) == 0);
            expect(GlassTransit.opposing(out | back) == arms);
            for (int face = 0; face < 6; face++) {
                int bit = 1 << face;
                // A pulse across one leg must never blank the standing water in a different leg.
                expect(GlassTransit.covers(out, 1, bit) == ((bit & arms) != 0));
                expect(!GlassTransit.covers(out, .99f, bit));
            }
            long start = 1L << 42;
            for (int frame = -12; frame < 180; frame++) {
                float rate = GlassTransit.pressure(start + Math.floorDiv(frame, 2), (frame & 1) * .5f, start, start + 86);
                expect(rate >= 0 && rate <= 1);
                expect(GlassTransit.covers(out, rate, arms) == (frame >= 6 && frame <= 156));
                expect((rate == 0) == (frame <= 0 || frame >= 172));
            }
        }
        int tee = GlassTransit.route(1, 1 << 2, false) | GlassTransit.route(2, 1 << 3, false);
        expect(GlassTransit.opposing(tee) == (1 << 2));
    }

    private static void expect(boolean pass) {
        if (!pass) throw new AssertionError();
    }
}
