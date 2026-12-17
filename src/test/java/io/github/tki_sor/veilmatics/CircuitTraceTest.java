package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.CircuitTrace;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.TransferPath;
import java.util.Random;
import java.util.HashMap;
import java.util.HashSet;

public final class CircuitTraceTest {
    private CircuitTraceTest() {}

    private static void independentCrossing() {
        var path = new TransferPath();
        for (long pos : new long[]{0, Long.MIN_VALUE, Long.MAX_VALUE, -1, 716246412L}) {
            path.clear();
            long aux = CircuitTrace.lowerLane(pos);
            int west = path.add(11, pos, 8_000);
            int east = path.add(pos, 12, 8_000);
            int north = path.add(21, aux, 2_000);
            int south = path.add(aux, 22, 2_000);
            check(path.throughput(pos) == 8_000 && path.throughput(aux) == 2_000);
            check(path.select(12) && path.step(west) == -2 && path.step(east) == -1);
            check(path.step(south) == 0 && path.step(north) == 0);
            check(path.select(21) && path.step(north) == 1 && path.step(south) == 2);
            check(path.step(west) == 0 && path.step(east) == 0);
            check(path.selectBoth(pos, aux) && path.step(west) == -1 && path.step(east) == 1);
            check(path.step(north) == -1 && path.step(south) == 1);
            check(path.select(pos) && path.step(south) == 0 && path.step(north) == 0);
            path.clear();
            path.add(21, aux, 500);
            check(path.selectBoth(pos, aux) && path.step(0) == -1);

            path.clear();
            long unseenWest = CircuitTrace.boundaryPort(pos, 4);
            long unseenSouth = CircuitTrace.boundaryPort(pos, 3);
            path.add(11, unseenWest, 500);
            path.add(unseenSouth, 22, 500);
            check(path.delivered(11) == 500 && path.received(22) == 500);
            check(!path.selectBoth(pos, aux));
            check(path.select(22) && path.step(1) == -1 && path.step(0) == 0);
        }
    }

    private static void sameFacePairs() {
        var batch = new CircuitTrace.Batch();
        int segment = CircuitTrace.pack(0, 0, 0, 5, 750);
        batch.add(segment, 1, 2);
        batch.add(segment, 3, 4);
        batch.add(segment, 1, 2);
        check(batch.size() == 2 && CircuitTrace.joules(batch.snapshot()[0]) == 1500
                && CircuitTrace.joules(batch.snapshot()[1]) == 750);
        for (int i = 0; i < 512; ++i) batch.add(CircuitTrace.pack(21, 0, 1, 2, 777), i, 22);
        for (int i = 1; i <= 60; ++i) batch.add(CircuitTrace.pack(3, 0, 0, 5, 250), i, 44);
        batch.add(segment, 3, 4);
        var pairs = batch.endpoints();
        var samples = batch.snapshot();
        check(pairs.length == samples.length && pairs.length == CircuitTrace.LIMIT);
        int parallel = 0;
        for (int i = 0; i < pairs.length; ++i) {
            if (CircuitTrace.dx(samples[i]) == 0) {
                check(CircuitTrace.joules(samples[i]) == 1500);
                check(pairs[i] == ((1L << 32) | 2) || pairs[i] == ((3L << 32) | 4));
                parallel++;
            } else check((int) pairs[i] == (CircuitTrace.dx(samples[i]) == 3 ? 44 : 22));
        }
        check(parallel == 2);
        batch.clear();
        batch.add(segment);
        check(batch.endpoints().length == 0);
        var keys = new HashSet<Long>();
        for (int x = -31; x <= 31; ++x) {
            long pos = (long) x << 38;
            check(keys.add(pos) && keys.add(CircuitTrace.lowerLane(pos)));
            for (int i = 0; i < 6; ++i) check(keys.add(CircuitTrace.boundaryPort(pos, i)));
            for (int id : new int[] {1, 2, 3, 32767, 32768, 65535, Integer.MAX_VALUE}) {
                check(keys.add(CircuitTrace.channel(pos, id)));
            }
        }
    }

    public static void main(String[] args) {
        sameFacePairs();
        independentCrossing();
        branches();
        loopedNetworks();
        loadsAndHistory();
        var batch = new CircuitTrace.Batch();
        for (int x = -30; x <= 30; x++) for (int y = -16; y < 16; y++) for (int z = -30; z <= 30; z++) {
            int sample = CircuitTrace.pack(x, y, z, 5, PowerWindow.LINE_J);
            check(CircuitTrace.dx(sample) == x && CircuitTrace.dy(sample) == y && CircuitTrace.dz(sample) == z);
            check(CircuitTrace.watts(sample) == 8000 && CircuitTrace.direction(sample) == 5);
            check(CircuitTrace.valid(sample) == (x*x + y*y + z*z <= 900));
        }
        int shortfall = CircuitTrace.deficit(-2, 4, 7, 1000);
        check(CircuitTrace.valid(shortfall) && CircuitTrace.deficient(shortfall)
                && CircuitTrace.watts(shortfall) == 2_000 && CircuitTrace.dx(shortfall) == -2);
        check(!CircuitTrace.valid(shortfall | 7 << 17));
        check(!CircuitTrace.valid(CircuitTrace.deficit(35, 0, 0, 240)));
        check(!CircuitTrace.valid(CircuitTrace.deficit(1, 0, 0, 0)));
        check(!CircuitTrace.valid(0));
        check(!CircuitTrace.valid(CircuitTrace.pack(0, 0, 0, 6, 100)));
        check(!CircuitTrace.valid(CircuitTrace.pack(1, 17, 4, 3, 100)));
        check(!CircuitTrace.valid(CircuitTrace.pack(1, -5, 4, -1, 100)));
        check(!CircuitTrace.valid(CircuitTrace.pack(1, -5, 4, 1, 4096)));
        int a = CircuitTrace.pack(2, -3, 4, 0, 2300);
        batch.add(a);
        batch.add(a);
        check(batch.size() == 1 && CircuitTrace.joules(batch.snapshot()[0]) == PowerWindow.LINE_J);
        var rng = new Random(182);
        for (int trial = 0; trial < 40; trial++) {
            batch.clear();
            var amounts = new HashMap<Integer,Integer>();
            var distances = new HashMap<Integer,Integer>();
            for (int i = 0; i < 2600; i++) {
                int x = rng.nextInt(-27,28), y = rng.nextInt(-12,13), z = rng.nextInt(-27,28);
                int sample = CircuitTrace.pack(x, y, z, rng.nextInt(6), rng.nextInt(1,300));
                batch.add(sample);
                if (CircuitTrace.valid(sample)) {
                    int id = sample & 0xFFFFF;
                    amounts.merge(id, CircuitTrace.joules(sample), Integer::sum);
                    distances.put(id, x*x+y*y+z*z);
                }
            }
            int cutoff = distances.values().stream().sorted().skip(CircuitTrace.LIMIT - 1).findFirst().orElseThrow();
            var seen = new HashSet<Integer>();
            for (int sample : batch.snapshot()) {
                int id = sample & 0xFFFFF;
                check(seen.add(id) && distances.get(id) <= cutoff);
                check(Math.min(PowerWindow.LINE_J, amounts.get(id)) == CircuitTrace.joules(sample));
            }
            check(seen.size() == CircuitTrace.LIMIT);
            for (var entry : distances.entrySet()) if (entry.getValue() < cutoff) check(seen.contains(entry.getKey()));
        }
        batch.clear();
        check(batch.size() == 0);
    }

    private static void loadsAndHistory() {
        var route = new TransferPath();
        // The two sources and three loads all read < 8 kW; the shared tee is exactly full.
        route.add(1, 0, 5_000);
        route.add(2, 0, 3_000);
        int feed = route.add(0, 3, 2_000);
        route.add(0, 4, 4_000);
        route.add(0, 5, 2_000);
        check(route.select(3) && route.step(feed) == -1);
        check(route.sourceThroughput(feed) == 8_000 && route.received(0) == 8_000
                && route.delivered(0) == 8_000 && route.throughput(0) == 8_000);
        check(route.received(3) == 2_000 && route.delivered(1) == 5_000);
        check(route.throughput(88) == 0 && route.received(88) == 0 && route.delivered(88) == 0);
        route.clear();
        route.add(9, 0, 2_000);
        route.add(0, 3, 1_500);
        check(route.throughput(0) == 2_000 && route.delivered(0) == 1_500);
        route.add(0, 6, Integer.MAX_VALUE);
        check(route.throughput(0) == Integer.MAX_VALUE);
        var trend = new CircuitTrace.Trend();
        for (int n = 1; n <= 8; n++) {
            int bits = trend.read(4, n, 10 * n, n * 800);
            check(bits == trend.read(4, n, 10 * n, n * 800));
            if (n == 8) check(bits == 0x87654321);
        }
        check(trend.read(4, 9, 90, 8_000) == 0xA8765432);
        check(trend.read(4, 10, 100, 0) == 0x0A876543);
        check(trend.read(0, 10, 100, 12) == 0x10000000);
        check(trend.read(0, 11, 160, 8_000) == 0xA0000000);
        check(trend.read(0, 13, 170, 4000) == 0x50000000);
        check(trend.read(0, 14, 10, 800) == 0x10000000);
        trend.clear();
        check(trend.read(0, 15, 20, 0) == 0);
    }

    private static void branches() {
        var route = new TransferPath();
        long a = Long.MIN_VALUE, b = 1L << 35, c = Long.MAX_VALUE;
        int supply = route.add(a, b);
        int spur = route.add(b, c);
        int idle = route.add(b, 0);
        int tail = route.add(c, 4);
        check(route.select(c) && route.step(supply) == -2 && route.step(spur) == -1
                && route.step(idle) == 0 && route.step(tail) == 1);
        check(route.select(b) && route.step(supply) == -1 && route.step(tail) == 2 && route.step(idle) == 1);
        check(!route.select(42) && route.step(tail) == 0);
        int back = route.add(4, b);
        check(route.select(c) && route.step(back) == -2 && route.step(tail) == 1 && route.step(idle) == 3);
        route.clear();
        for (int i = 0; i < CircuitTrace.LIMIT; i++) check(route.add(i, i + 1) == i);
        check(route.add(450, 451) == -1 && route.select(0) && route.step(route.size() - 1) == route.size());
        route.clear();
        for (int i = 0; i < CircuitTrace.LIMIT; i++) check(route.add(i * 2L, i * 2L + 1) == i);
        check(route.select(1) && route.step(0) == -1 && route.step(1) == 0 && route.add(0, 0) == -1);
        route.clear();
        check(route.size() == 0 && !route.select(a));
    }

    /// Compare the renderer's two directed walks with an independent all-pairs
    /// calculation. Both water and power can have parallel paths and return loops.
    private static void loopedNetworks() {
        var route = new TransferPath();
        var rng = new Random(0x1EAFL);
        final int n = 16, unreachable = n * 2;
        for (int trial = 0; trial < 96; trial++) {
            route.clear();
            long[] address = new long[n];
            int[][] distance = new int[n][n];
            int[] incoming = new int[n], outgoing = new int[n];
            for (int i = 0; i < n; i++) {
                address[i] = (rng.nextLong() & ~15L) | i;
                java.util.Arrays.fill(distance[i], unreachable);
                distance[i][i] = 0;
            }
            int links = trial + 1;
            int[] from = new int[links], to = new int[links];
            for (int i = 0; i < links; i++) {
                int a = from[i] = rng.nextInt(n);
                int b = to[i] = (a + rng.nextInt(1, n)) % n;
                int flow = rng.nextInt(1, 4_001);
                check(route.add(address[a], address[b], flow) == i);
                outgoing[a] += flow;
                incoming[b] += flow;
                distance[a][b] = 1;
            }
            for (int k = 0; k < n; k++) for (int a = 0; a < n; a++) for (int b = 0; b < n; b++)
                distance[a][b] = Math.min(distance[a][b], distance[a][k] + distance[k][b]);
            for (int focus = 0; focus < n; focus++) {
                int load = Math.max(incoming[focus], outgoing[focus]);
                check(route.select(address[focus]) == (load != 0));
                check(route.throughput(address[focus]) == load);
                for (int i = 0; i < links; i++) {
                    int upstream = distance[to[i]][focus], downstream = distance[focus][from[i]];
                    // A loop segment equally far around both ways is marked as supply.
                    int expected = Math.min(upstream, downstream) == unreachable ? 0
                            : upstream <= downstream ? -(upstream + 1) : downstream + 1;
                    check(route.step(i) == expected);
                    check(route.source(i) == route.vertex(address[from[i]]));
                    check(route.sink(i) == route.vertex(address[to[i]]));
                }
            }
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
