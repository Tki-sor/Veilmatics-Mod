package io.github.tki_sor.veilmatics.client;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;

/// Offline input replay for the two-dimensional placement solver, not an FPS test.
/// Compile with FactorySpace, InspectorLayout and their two pure tests. No Minecraft runtime and no wall-clock threshold in the test suite.
public final class FactorySpaceReplay {
    private static final int[][] WINDOWS = {{320,180}, {320,240}, {384,216}, {427,240},
            {480,270}, {512,288}, {640,360}, {854,480}, {1280,720}};
    private static final int FRAMES = WINDOWS.length * 4 * 7 * 2;
    private static volatile long sample;

    private FactorySpaceReplay() {}

    static long replay(int candidates) {
        long checksum = 11;
        for (var window : WINDOWS) {
            int w = window[0], h = window[1];
            for (int variant = 0; variant < 4; variant++) {
                for (int pose = 0; pose < 7; pose++) {
                    int x = switch (pose) {
                        case 0, 2 -> w * 2 / 9;
                        case 1, 3 -> w * 7 / 9;
                        case 4 -> w - 1;
                        default -> w / 2;
                    };
                    int y = switch (pose) {
                        case 0, 1 -> h / 8;
                        case 2, 3 -> h * 7 / 8;
                        case 5 -> h - 1;
                        default -> h / 2;
                    };
                    for (int wide = 0; wide < 2; wide++) {
                        var area = FactorySpaceTest.obstacles(w, h, (variant & 1) != 0, (variant & 2) != 0);
                        int radius = wide == 1 ? 42 : 18;
                        var pins = InspectorLayoutTest.projection(x,y,6,radius,0);
                        var key = InspectorLayout.arrange(area,x,y,radius,wide == 1 ? 180 : 90,
                                1,true,pins,null,-1,-1);
                        if (key == null) {
                            checksum += 17;
                            continue;
                        }
                        var r = key.label();
                        checksum = checksum * 31 + (r.x() + 31L * r.y()) * r.h() + key.keys().length;
                        if (candidates == 0) continue;
                        var note = area.detail(r.x() + r.w()/2, r.y()+5, 108, 32, x, y, 23);
                        if (note != null) {
                            area.reserve(note);
                            checksum ^= note.y() * 17 + note.x();
                        }
                        int count = 0, limit = Math.clamp(w / 120, 2, 6);
                        for (int i = 0; i < candidates && count < limit; i++) {
                            int nx = x + (i % 3) * 15 - 10, ny = y + (i % 4) * 14 - 8, width = 77 + 17 * (i % 5);
                            var tag = area.place(nx, ny, width, 14, 8);
                            if (tag == null) tag = area.place(nx, ny, width - 27, 14, 8);
                            if (tag == null) continue;
                            area.reserve(tag);
                            count++;
                            checksum = checksum * 31 + tag.y() * w + tag.x();
                        }
                    }
                }
            }
        }
        return checksum;
    }

    public static void main(String[] args) {
        if (!(ManagementFactory.getThreadMXBean() instanceof ThreadMXBean meter)
                || !meter.isCurrentThreadCpuTimeSupported() || !meter.isThreadAllocatedMemorySupported())
            throw new UnsupportedOperationException("Run with a JDK that exposes thread CPU time and allocations");
        if (!meter.isThreadCpuTimeEnabled()) meter.setThreadCpuTimeEnabled(true);
        if (!meter.isThreadAllocatedMemoryEnabled()) meter.setThreadAllocatedMemoryEnabled(true);
        long id = Thread.currentThread().threadId();
        for (int i = 0; i < 24; i++) sample = replay(i % 2 == 0 ? 0 : 12);
        for (int candidates : new int[]{0, 6, 24}) {
            long[] ns = new long[32];
            long bytes = 0;
            for (int i = 0; i < ns.length; i++) {
                long before = meter.getThreadAllocatedBytes(id);
                long start = meter.getCurrentThreadCpuTime();
                sample = replay(candidates);
                ns[i] = (meter.getCurrentThreadCpuTime() - start) / FRAMES;
                bytes += meter.getThreadAllocatedBytes(id) - before;
            }
            Arrays.sort(ns);
            System.out.printf("candidates=%d frames=%d median-of-means=%d ns/layout bytes/layout=%d hash=%016x%n",
                    candidates, ns.length * FRAMES, (ns[15] + ns[16]) / 2, bytes / (ns.length * FRAMES), sample);
        }
    }
}
