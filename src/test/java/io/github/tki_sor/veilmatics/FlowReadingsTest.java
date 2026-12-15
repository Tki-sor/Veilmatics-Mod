package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.CircuitTrace;
import io.github.tki_sor.veilmatics.simulation.FlowReadings;
import io.github.tki_sor.veilmatics.simulation.GlassTransit;
import java.util.Random;

/// Run without the game: terminal split sums, map boundaries and asynchronous delivery timing.
public final class FlowReadingsTest {
    private FlowReadingsTest() {}

    public static void main(String[] args) {
        glass();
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
        expect(!FlowReadings.valid(6 << 17) && !FlowReadings.valid(-1));
        var meter = new FlowReadings.Batch();
        int main = FlowReadings.address(0, 0, 0, 0, false);
        int hot = FlowReadings.address(0, 0, 0, 0, true);
        int bend = FlowReadings.address(0, 0, 0, 3, false);
        meter.add(main, 333); meter.add(bend, 666); meter.add(main, 333); meter.add(hot, 1000); meter.add(main, 334);
        expect(meter.size() == 3 && FlowReadings.amount(meter.snapshot()[0]) == 1_000);
        expect(FlowReadings.amount(meter.snapshot()[1]) == 666 && FlowReadings.hot(FlowReadings.route(meter.snapshot()[2])));
        meter.clear();
        for (int x = -11; x <= 11; x++) for (int z = -10; z < 10; z++)
            meter.add(FlowReadings.address(x, 1, z, 0, false), 1000);
        expect(meter.size() == CircuitTrace.LIMIT);
        meter.clear();
        meter.add(main, Integer.MAX_VALUE); meter.add(main, 1);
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
        System.out.println(mapped + " directed addresses, 10,000 real-time windows and collector bounds passed");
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
