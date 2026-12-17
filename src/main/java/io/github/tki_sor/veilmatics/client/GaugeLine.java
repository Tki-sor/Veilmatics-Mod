package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.RailShape;

/// One vanilla rail per horizontal metre. The lower end alone carries a
/// climb. Allocating heights only after both sides of a pin are known avoids
/// asking the corner to be both a turn and a gradient.
final class GaugeLine {
    enum Fault { NONE, RISE, RETURN, VALLEY, BRANCH, BEND, SWITCH, DETECTOR, DECK, CHANGED }
    record Mark(int index, Fault fault) {
        static final Mark OK = new Mark(-1, Fault.NONE);
        boolean blocked() { return index >= 0; }
    }
    record Plot(List<BlockPos> points, boolean overflow, Mark issue) {}

    private GaugeLine() {}

    static Plot plot(List<BlockPos> pins, List<Boolean> axes, boolean xFirst) {
        return plot(pins, axes, xFirst, null);
    }

    static Plot plot(List<BlockPos> pins, List<Boolean> axes, boolean xFirst, Predicate<BlockPos> bed) {
        if (pins.isEmpty()) return new Plot(List.of(), false, Mark.OK);
        var path = new ArrayList<BlockPos>();
        path.add(pins.getFirst().immutable());
        int[] ends = new int[pins.size()];
        for (int n = 1; n < pins.size(); n++) {
            var end = pins.get(n);
            boolean x = n <= axes.size() ? axes.get(n - 1) : xFirst;
            var before = pins.get(n - 1);
            if (before.getX() == end.getX() && before.getZ() == end.getZ())
                return new Plot(List.copyOf(path), false, new Mark(path.size() - 1, Fault.RISE));
            int i = before.getX(), k = before.getZ();
            while (i != end.getX() || k != end.getZ()) {
                if (path.size() == BuildRoute.MAX_CELLS)
                    return new Plot(List.copyOf(path), true, Mark.OK);
                if (x ? i != end.getX() : k == end.getZ()) i += Integer.compare(end.getX(), i);
                else k += Integer.compare(end.getZ(), k);
                path.add(new BlockPos(i, before.getY(), k));
            }
            ends[n] = path.size() - 1;
        }

        int[] delta = new int[path.size()];
        for (int n = 1; n < pins.size(); n++) {
            int start = ends[n - 1], end = ends[n];
            int y = pins.get(n - 1).getY();
            long dy = (long) pins.get(n).getY() - y;
            if (dy != 0 && bed != null && followBed(path, start, end, y, pins.get(n).getY(), bed)) continue;
            int allowed = 0;
            for (int i = start + 1; i <= end; i++) {
                if (dy != 0 && turn(path, dy > 0 ? i - 1 : i)) continue;
                delta[i] = ++allowed;
            }
            if (Math.abs(dy) > allowed)
                return new Plot(List.copyOf(path), false, new Mark(end, Fault.RISE));
            for (int i = start + 1; i <= end; i++) {
                if (delta[i] == 0) delta[i] = i == start + 1 ? 0 : delta[i - 1];
                long rise = delta[i] * Math.abs(dy);
                int gain = (int) ((rise + (allowed - (dy > 0 ? 1 : 0)) / 2) / allowed);
                var p = path.get(i);
                path.set(i, new BlockPos(p.getX(), y + Long.signum(dy) * gain, p.getZ()));
            }
        }

        var seen = new HashSet<BlockPos>();
        for (int i = 0; i < path.size(); i++) {
            var p = path.get(i);
            if (!seen.add(p) || seen.contains(p.above()) || seen.contains(p.below()))
                return new Plot(List.copyOf(path), false, new Mark(i, Fault.RETURN));
            if (i > 0 && i + 1 < path.size() && path.get(i - 1).getY() > p.getY() && path.get(i + 1).getY() > p.getY())
                return new Plot(List.copyOf(path), false, new Mark(i, Fault.VALLEY));
            for (var side : Direction.Plane.HORIZONTAL) {
                var adjacent = p.relative(side);
                var previous = i == 0 ? null : path.get(i - 1);
                for (int up = -1; up <= 1; up++) {
                    var q = adjacent.above(up);
                    if (!q.equals(previous) && seen.contains(q))
                        return new Plot(List.copyOf(path), false, new Mark(i, Fault.BRANCH));
                }
            }
        }
        return new Plot(List.copyOf(path), false, Mark.OK);
    }

    /// A built ramp can rise earlier or later than the ideal grade. A seat
    /// and another one immediately above it cannot both have rigid support;
    /// at most two probes per column are needed, in the pins' height range.
    /// If anything disagrees, keep the uniform preview and mark the bad bed.
    private static boolean followBed(List<BlockPos> path, int start, int end, int y, int target, Predicate<BlockPos> bed) {
        int step = Integer.compare(target, y);
        for (int i = start + 1; i <= end; i++) {
            var p = path.get(i);
            var flat = new BlockPos(p.getX(), y, p.getZ());
            if (!bed.test(flat)) {
                if (y == target || turn(path, step > 0 ? i - 1 : i)) return false;
                flat = flat.above(step);
                if (!bed.test(flat)) return false;
                y += step;
            }
            path.set(i, flat);
        }
        return y == target;
    }

    static boolean turn(List<BlockPos> path, int i) {
        if (i == 0 || i + 1 >= path.size()) return false;
        var before = path.get(i - 1);
        var after = path.get(i + 1);
        return before.getX() != after.getX() && before.getZ() != after.getZ();
    }

    static Direction side(BlockPos from, BlockPos to) {
        if (from.getX() != to.getX()) return from.getX() < to.getX() ? Direction.EAST : Direction.WEST;
        return from.getZ() < to.getZ() ? Direction.SOUTH : Direction.NORTH;
    }

    static RailShape shape(List<BlockPos> path, int i) {
        var p = path.get(i);
        var a = path.get(i == 0 ? 1 : i - 1);
        var b = path.get(i + 1 == path.size() ? i - 1 : i + 1);
        if (a.getY() > p.getY() || b.getY() > p.getY()) {
            return switch (side(p, a.getY() > p.getY() ? a : b)) {
                case NORTH -> RailShape.ASCENDING_NORTH;
                case SOUTH -> RailShape.ASCENDING_SOUTH;
                case WEST -> RailShape.ASCENDING_WEST;
                default -> RailShape.ASCENDING_EAST;
            };
        }
        if (!turn(path, i))
            return a.getX() == p.getX() ? RailShape.NORTH_SOUTH : RailShape.EAST_WEST;
        boolean south = a.getZ() > p.getZ() || b.getZ() > p.getZ();
        boolean east = a.getX() > p.getX() || b.getX() > p.getX();
        return south ? east ? RailShape.SOUTH_EAST : RailShape.SOUTH_WEST
                : east ? RailShape.NORTH_EAST : RailShape.NORTH_WEST;
    }
}
