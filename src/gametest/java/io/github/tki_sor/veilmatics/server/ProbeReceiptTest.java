package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.CircuitTrace;
import io.github.tki_sor.veilmatics.simulation.FlowReadings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.level.ChunkPos;

/// Section-wise receipts use the old origin for both the power and hydraulic traces.
/// Probe each route against the actual two tracking views, including negative seams.
public final class ProbeReceiptTest {
    private ProbeReceiptTest() {}

    public static void walk(GameTestHelper test) {
        int retained = 0, removed = 0, seam = 0;
        // The .31 tracking mask pads by two chunks. From the very last
        // block of a chunk, the dropped edge lies beyond our 30 block probe.
        // Start six blocks before the border as well, on both sides of zero.
        for (int x : new int[]{-33, -32, -31, -11, -6, -1, 0, 1, 5, 10, 15, 16, 17}) {
            var centre = new BlockPos(x, 77, -x - 1);
            var previous = ChunkTrackingView.of(ChunkPos.containing(centre), 2);
            int initial = GridObservers.footprint(centre, previous);
            test.assertValueEqual(GridObservers.footprint(centre, ChunkTrackingView.EMPTY), 0, "退出后无观测区");
            for (int offset : new int[]{-6, 6}) {
                var current = ChunkTrackingView.of(ChunkPos.containing(centre.offset(offset, 0, -offset)), 1);
                int shared = initial & GridObservers.footprint(centre, current);
                for (int dx = -30; dx <= 30; dx++) {
                    for (int dz = -30; dz <= 30; dz += 3) {
                        int loss = CircuitTrace.deficit(dx, 0, dz, 50);
                        if (!CircuitTrace.valid(loss)) continue;
                        var a = centre.offset(dx, 0, dz);
                        boolean at = visible(a, previous) && visible(a, current);
                        if (GridObservers.inView(centre, shared, loss) != at) test.fail("欠供点越界 " + a);
                        int rootIn = FlowReadings.tap(dx, 0, dz, false, false);
                        int rootOut = FlowReadings.tap(dx, 0, dz, true, true);
                        if (GridObservers.inView(centre, shared, rootIn) != at ||
                                GridObservers.inView(centre, shared, rootOut) != at) test.fail("管端计量越界 " + a);
                        for (Direction face : Direction.values()) {
                            var b = a.relative(face);
                            boolean both = at && visible(b, previous) && visible(b, current);
                            int wire = CircuitTrace.pack(dx, 0, dz, face.ordinal(), 50);
                            int pipe = FlowReadings.address(dx, 0, dz, face.ordinal(), (dx & 1) == 1);
                            if (GridObservers.inView(centre, shared, wire) != both ||
                                    GridObservers.inView(centre, shared, pipe) != both)
                                test.fail("追踪范围与真实可见两端不符：" + a + " → " + b);
                            if (both) retained++;
                            else if (at) seam++;
                            else removed++;
                        }
                    }
                }
            }
        }
        test.assertTrue(retained > 0, "同屏组必须有样本");
        test.assertTrue(removed > 0, "离屏组必须有样本");
        test.assertTrue(seam > 0, "跨界组必须有样本");
    }

    private static boolean visible(BlockPos at, ChunkTrackingView target) {
        return target.contains(at.getX() >> 4, at.getZ() >> 4);
    }
}
