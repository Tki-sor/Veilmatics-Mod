package io.github.tki_sor.veilmatics.simulation;

import java.util.BitSet;

public final class ModuleSpanTest {
    public static void main(String[] args) {
        int observed = 0;
        for (int dx = -31; dx <= 31; dx++) {
            for (int dz = -31; dz <= 31; dz++) {
                for (int dy : new int[]{-15, -3, 0, 3, 15}) {
                    if (!ModuleSpan.allowed(dx, dy, dz)) continue;
                    var frame = new ModuleSpan(dx, dy, dz);
                    check(frame.equals(frame.turn(1).turn(1).turn(1).turn(1)));
                    check(frame.turn(1).width() == frame.depth() && frame.turn(3).depth() == frame.width());
                    check(frame.turn(1).x() == -dz && frame.turn(1).z() == dx);
                    check(!frame.valid(16384) && !frame.valid(-1));
                    for (int x : new int[]{0, dx / 2, dx}) for (int z : new int[]{0, dz / 2, dz})
                        for (int y : new int[]{0, dy / 2, dy}) {
                            int key = frame.pack(x, y, z);
                            check(frame.valid(key) && x == frame.dx(key) && y == frame.dy(key) && z == frame.dz(key));
                            check(frame.turn(1).contains(-z, y, x));
                            observed++;
                        }
                }
            }
        }
        var full = new ModuleSpan(31, -3, -31);
        var distinct = new BitSet();
        for (int p = 0; p < 16384; p++) if (full.valid(p)) distinct.set(full.pack(full.dx(p), full.dy(p), full.dz(p)));
        check(distinct.cardinality() == 4096);
        check(!ModuleSpan.allowed(31, 4, 31));
        check(!ModuleSpan.allowed(Long.MIN_VALUE, 0, 0));
        check(!ModuleSpan.allowed(0, Integer.MIN_VALUE, 0));
        check(!ModuleSpan.allowed(0, 0, Long.MAX_VALUE));
        check(!ModuleSpan.allowed(0, 16, 0));
        check(!ModuleSpan.allowed(0, -16, 0));
        check(!ModuleSpan.allowed(-32, 0, 0));
        System.out.println("Module survey: " + observed + " offsets and all 4096 boundary cells retained.");
    }

    private static void check(boolean pass) {
        if (!pass) throw new AssertionError("survey geometry");
    }
}
