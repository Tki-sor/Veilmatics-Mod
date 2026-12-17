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
                            plot(frame,key);
                            observed++;
                        }
                }
            }
        }
        floors();
        snap();
        rows();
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

    private static void rows() {
        var unit = new ModuleSpan(-4, -1, 0);
        check(ModuleRow.limit(unit, 6, 1, true) == 5);
        check(ModuleRow.limit(unit, 6, 1, false) == 16);
        check(ModuleRow.limit(unit, 120, 1, false) == 3);
        check(ModuleRow.limit(new ModuleSpan(-15, 15, 3), 6, 1, false) == 3);
        check(!new ModuleRow(6, 1, true).fits(unit, 6));
        check(!new ModuleRow(2, 0, true).fits(unit, 6));
        check(!new ModuleRow(Integer.MAX_VALUE, 1, false).fits(unit, 6));
        check(!new ModuleRow(2, Integer.MAX_VALUE, false).fits(unit, 6));
        check(!new ModuleRow(1, 1, true).fits(unit, 6));
        for (var row : new ModuleRow[]{new ModuleRow(5, 1, true), new ModuleRow(16, 1, false)}) {
            var span = row.span(unit);
            var seen = new BitSet();
            for (int i = 0; i < row.count(); i++) for (int x = -4; x <= 0; x++) {
                int key = span.pack(x + i * row.stepX(unit), -1, i * row.stepZ(unit));
                check(!seen.get(key));
                seen.set(key);
            }
        }
    }

    private static void snap() {
        for (var span : new ModuleSpan[]{new ModuleSpan(17,2,6), new ModuleSpan(-17,-2,-6),
                new ModuleSpan(0,1,-15), new ModuleSpan(1,0,0), new ModuleSpan(-5,8,7)}) {
            for (int key : new int[]{-1, 0, span.pack(span.x(),span.y(),span.z()), span.pack(span.x()/2,0,span.z()/2)}) {
                for (int oldTurn=0; oldTurn<4; oldTurn++) for (int turn=0; turn<4; turn++) {
                    var a = new ModulePlot(span,oldTurn);
                    var b = new ModulePlot(span,turn);
                    var old = a.pivot(key);
                    var next = b.pivot(key);
                    check(old.y() == next.y());
                    var u = span.turn(oldTurn);
                    var v = span.turn(turn);
                    for (int k : new int[]{0,1,32}) for (int d : new int[]{-1,1}) {
                        var along = b.step(oldTurn,key,d,0,k);
                        var across = b.step(oldTurn,key,0,d,k);
                        check(along.z()+next.z() == old.z() && across.x()+next.x() == old.x());
                        check(along.y() == 0 && across.y() == 0);
                        check(d * along.x() + Math.min(0,d*v.x()) - Math.max(0,d*u.x()) == k + 1);
                        check(d * across.z() + Math.min(0,d*v.z()) - Math.max(0,d*u.z()) == k + 1);
                        if (oldTurn == turn) {
                            check(along.x() == d*(k+u.width()) && along.z() == 0);
                            check(across.z() == d*(k+u.depth()) && across.x() == 0);
                        }
                    }
                }
            }
        }
        var river = new ModuleSpan(17,2,6);
        var bay = new ModulePlot(river,2);
        var crate = bay.pivot(river.pack(17,0,3));
        check(17-crate.x() == 34 && 2-crate.z() == 5);
        var jig = bay.pivot(river.pack(16,0,3));
        check(34+jig.x() == 18 && 5+jig.z() == 2);
    }

    private static void plot(ModuleSpan frame, int key) {
        int x = frame.dx(key), z = frame.dz(key);
        for (int turn=0; turn<4; turn++) {
            var sheet = new ModulePlot(frame, turn);
            var rotated = frame.turn(turn);
            int c = sheet.column(key), r = sheet.row(key);
            check(c == x - Math.min(0, rotated.x()) && r == z - Math.min(0, rotated.z()));
            check(sheet.y(sheet.floor(key)) == frame.dy(key));
            check(sheet.pivot(key).equals(new ModulePlot.Offset(x,frame.dy(key),z)));
            check(sheet.key(c, sheet.floor(key), r) == key);
            int pin = sheet.address(key);
            check(sheet.resolve(pin) == key && ModulePlot.eastOf(pin) == c
                    && ModulePlot.southOf(pin) == r && ModulePlot.floorOf(pin) == sheet.floor(key));
            check(sheet.resolve(-1) == -1 && sheet.resolve(ModulePlot.ADDRESSES) == -1);
            check(sheet.key(-1, 0, r) < 0 && sheet.key(c, -1, r) < 0 && sheet.key(c, 0, -1) < 0);
            check(sheet.key(sheet.width(), 0, r) < 0 && sheet.key(c, sheet.floors(), r) < 0
                    && sheet.key(c, 0, sheet.depth()) < 0);
            int next = -z;
            z = x;
            x = next;
        }
    }

    private static void floors() {
        for (int dy = -15; dy <= 15; dy++) {
            var sheet = new ModulePlot(new ModuleSpan(-4,dy,2), 0);
            for (int low = 0; low < sheet.floors(); low++) for (int high=low; high<sheet.floors(); high++) {
                var cut = sheet.cut(low,high);
                int start = cut.start(), end = cut.end();
                check(Math.abs(end-start)+1 == high-low+1);
                check(sheet.narrower(start,end) == (low > 0 || high < sheet.floors()-1));
                check(!sheet.narrower(start,dy+ (dy < 0 ? -1 : 1)));
                if (high > low) check(!sheet.narrower(end,start));
            }
        }
    }

    private static void check(boolean pass) {
        if (!pass) throw new AssertionError("survey geometry");
    }
}
