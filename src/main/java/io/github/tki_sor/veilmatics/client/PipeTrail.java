package io.github.tki_sor.veilmatics.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/// One bill of materials per site, one turn decision per visit. A path can
/// double back through a saddle on another axis, but never turn inside it.
record PipeTrail(BuildRoute.Result route, Map<BlockPos, Integer> visits) {
    private static final int BEND = 64;
    private static final int SIDES = 63;
    enum Conflict { NONE, TURN, SHUT, REMOVED, JOIN }

    static PipeTrail trace(List<BlockPos> waypoints, List<Boolean> axes, boolean xFirst) {
        var marks = new Walk();
        var route = BuildRoute.trace(waypoints, axes, xFirst, 1, marks::step);
        return new PipeTrail(route, Map.copyOf(marks.joints));
    }

    int arms(BlockPos site) { return visits.getOrDefault(site, 0) & SIDES; }

    Conflict check(BlockPos pos, int open, boolean saddle, boolean requiredSaddle) {
        if (requiredSaddle && !saddle) return Conflict.REMOVED;
        int joint = visits.getOrDefault(pos, 0);
        if (saddle && (joint & (BEND | 1 << Direction.UP.ordinal() | 1 << Direction.DOWN.ordinal())) != 0)
            return Conflict.TURN;
        return (joint & SIDES & ~open) == 0 ? Conflict.NONE : Conflict.SHUT;
    }

    /// Extending a run through another continuous bore would permanently
    /// connect them. Require a deliberate pin or an already isolated saddle.
    boolean joins(BlockPos pos, int existing, int predicted, boolean pinned) {
        final int x = 1 << Direction.WEST.ordinal() | 1 << Direction.EAST.ordinal();
        final int z = 1 << Direction.SOUTH.ordinal() | 1 << Direction.NORTH.ordinal();
        final int horizontal = x | z;
        if (pinned || (existing & horizontal) == horizontal || (predicted & horizontal) != horizontal) return false;
        int route = arms(pos);
        return (route & x) == x || (route & z) == z;
    }

    private static final class Walk {
        final Map<BlockPos, Integer> joints = new HashMap<>();
        private Direction.Axis entered;

        void step(BlockPos from, BlockPos to) {
            var side = to.getY() != from.getY() ? to.getY() > from.getY() ? Direction.UP : Direction.DOWN
                    : to.getX() != from.getX() ? to.getX() > from.getX() ? Direction.EAST : Direction.WEST
                    : to.getZ() > from.getZ() ? Direction.SOUTH : Direction.NORTH;
            int bend = entered != null && entered != side.getAxis() ? BEND : 0;
            entered = side.getAxis();
            joints.merge(from, bend | 1 << side.ordinal(), (a, b) -> a | b);
            joints.merge(to, 1 << side.getOpposite().ordinal(), (a, b) -> a | b);
        }
    }
}
