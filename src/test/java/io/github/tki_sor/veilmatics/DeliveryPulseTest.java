package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.DeliveryPulse;
import io.github.tki_sor.veilmatics.simulation.MachineOutput;
import java.util.Random;

public final class DeliveryPulseTest {
    private static void check(boolean valid) {
        if (!valid) throw new AssertionError("Belt readout lost a completed time slot");
    }

    public static void main(String[] args) {
        var meter = new DeliveryPulse(100);
        for (int i = 100; i <= 110; ++i) {
            check(meter.delivered(i) && meter.delivered(i));
            if (i < 110) check(meter.samples() == 0 && meter.spans() == 0);
        }
        check(meter.spans() == 1 && meter.samples() == 0xA0000000);
        meter.observe(130);
        check(meter.spans() == 3 && meter.samples() == 0x01A00000);
        meter.observe(160);
        meter.observe(180);
        check(meter.samples() == 0x1A && meter.spans() == 8);
        check(DeliveryPulse.total(meter.samples()) == 11);
        meter.observe(190);
        check(meter.samples() == 1);
        check(!meter.delivered(221));
        meter.observe(222);
        check(meter.samples() == 0 && meter.spans() == 0);
        check(meter.delivered(224));
        meter.observe(223);
        check(meter.samples() == 0 && meter.spans() == 0);
        check(meter.delivered(223));
        meter.observe(233);
        check(meter.samples() == 0x10000000);

        // Compare with a simple, unbounded event log: multiple viewers, missing polls,
        // arbitrary poll phase, no production, and periods of saturated deliveries.
        Random random = new Random(0x1280D);
        int[] events = new int[120_000];
        int origin = 0, previousPoll = 0;
        meter = new DeliveryPulse(0);
        for (int tick = 0; tick < events.length; ++tick) {
            boolean expired = tick - previousPoll > DeliveryPulse.LEASE;
            if (random.nextInt(5) == 0) {
                meter.observe(tick);
                if (expired) origin = tick;
                previousPoll = tick;
                expired = false;
                int end = tick - (tick - origin) % DeliveryPulse.SPAN;
                int spans = Math.min(DeliveryPulse.WIDTH, (end - origin) / DeliveryPulse.SPAN);
                int start = end - DeliveryPulse.SPAN * spans;
                int expected = 0, count = 0;
                for (int i = start; i < end; ++i) {
                    expected += events[i] << (4 * (7 - (end - 1 - i) / DeliveryPulse.SPAN));
                    count += events[i];
                }
                check(meter.spans() == spans && meter.samples() == expected);
                check(DeliveryPulse.total(meter.samples()) == count);
                meter.observe(tick);
                check(meter.spans() == spans && meter.samples() == expected);
            }
            if ((tick / 100) % 3 == 0 || ((tick / 100) % 3 == 1 && random.nextInt(6) == 0)) {
                check(meter.delivered(tick) != expired);
                if (!expired) events[tick] = 1;
            }
        }
        System.out.println("Belt readout agrees with the 120,000 tick transfer ledger");
        machineReceipts();
    }
    /// The control loop may idle; there is no implicit production between observations.
    private static void machineReceipts() {
        var meter = new MachineOutput();
        check(meter.sampleTicks(10) == 0 && meter.items(10) == 0);
        meter.observe(17, 1, 0, true);
        meter.observe(27, 1, 8, true);
        meter.observe(27, 1, 8, true);
        check(meter.items(27) == 8 && meter.batches(27) == 1 && meter.sampleTicks(27) == 11);
        meter.observe(57, 1, 0, true);
        check(meter.items(106) == 8 && meter.sampleTicks(106) == 80 && meter.items(107) == 0);
        meter.observe(117, 2, 4, false);
        check(meter.itemId() == 2 && !meter.wired() && meter.batches(117) == 1 && meter.items(117) == 4);
        meter.observe(127, 3, 0, true);
        check(meter.batches(127) == 0 && meter.sampleTicks(127) == 1 && meter.wired());
        meter.observe(11, 3, 1, true);
        check(meter.sampleTicks(11) == 1 && meter.items(11) == 1 && meter.sampleTicks(91) == 0);

        final int steps = 120_000;
        int[] issued = new int[steps];
        Random random = new Random(3107);
        int product = 7, first = 0, last = -1;
        for (int now = 0, at = 0; now < steps; now++) {
            if (now == at) {
                if (random.nextInt(31) == 0) {
                    first = now;
                    product++;
                }
                if (now - last >= MachineOutput.TICKS) first = now;
                int quantity = random.nextBoolean() ? 0 : 1 << random.nextInt(4);
                issued[now] = quantity;
                meter.observe(now, product, quantity, true);
                last = now;
                at += random.nextInt(17) == 0 ? 100 : 10 + random.nextInt(5);
            }
            int items = 0, batches = 0;
            for (int j = Math.max(first, now - MachineOutput.TICKS + 1); j <= now; ++j) {
                items += issued[j];
                if (issued[j] > 0) batches++;
            }
            int observed = now - last >= MachineOutput.TICKS ? 0 : Math.min(MachineOutput.TICKS, now - first + 1);
            if (meter.items(now) != items || meter.batches(now) != batches || meter.sampleTicks(now) != observed
                    || meter.itemId() != product) throw new AssertionError("Machine ledger at tick " + now);
        }
        System.out.println("Primary output matches 120,000 receipt ticks including stops, selection changes and skips");
    }
}
