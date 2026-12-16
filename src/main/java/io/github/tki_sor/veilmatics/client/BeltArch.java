package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.BeltLayout;
import io.github.tki_sor.veilmatics.server.ConveyorGeometry;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/// One explicit detour over a bank of perpendicular working belts. User pins,
/// inlet and outlet stay where they were. A saved arch never follows a lower
/// line after the player has accepted the suggested profile.
record BeltArch(BlockPos start, BlockPos end, BlockPos first, BlockPos last) {
    enum Seat { OPEN, CROSS, FIXED, OCCUPIED }

    static @Nullable BeltArch over(ClientLevel level, BlockPos start, BlockPos end) {
        var axis = start.getZ() == end.getZ() ? Direction.Axis.X : Direction.Axis.Z;
        return span(start, end, pos -> {
            if (!BeltLayout.present(level, pos) || !BeltLayout.present(level, pos.above()))
                return Seat.OCCUPIED;
            var old = level.getBlockState(pos);
            if (old.is(ContentRegistry.BELT.get()) && ConveyorGeometry.slope(old) == Slope.FLAT) {
                if (TransportBlock.output(old).getAxis() == axis) return Seat.FIXED;
                return level.isEmptyBlock(pos.above()) ? Seat.CROSS : Seat.OCCUPIED;
            }
            if (!old.canBeReplaced() || old.hasBlockEntity()
                    || ConveyorGeometry.slope(level.getBlockState(pos.below())) != Slope.FLAT) return Seat.OCCUPIED;
            return level.isEmptyBlock(pos.above()) ? Seat.OPEN : Seat.FIXED;
        });
    }

    /// Require a flat landing beyond each ramp. Neither a fast belt nor a
    /// user-pinned turn may become a ramp. At most one gap between rails.
    static @Nullable BeltArch span(BlockPos start, BlockPos end, Function<BlockPos, Seat> read) {
        int dx = Integer.compare(end.getX(), start.getX()), dz = Integer.compare(end.getZ(), start.getZ());
        if (start.getY() != end.getY() || (dx == 0) == (dz == 0)) return null;
        int n = start.distManhattan(end);
        if (n < 4 || n >= BeltLayout.LIMIT) return null;
        int first = 0, last = 0, fixed = 0;
        for (int i = 1; i < n; i++) {
            var cell = read.apply(start.offset(i * dx, 0, i * dz));
            if (cell == Seat.OCCUPIED) return null;
            if (cell == Seat.FIXED) {
                if (last != 0 && i == last + 1) return null;
                fixed = i;
            }
            if (cell != Seat.CROSS) continue;
            if (i < 2 || i > n - 2 || fixed == i - 1) return null;
            if (first == 0) first = i;
            else if (i > last + 2 || fixed > last) return null;
            last = i;
        }
        if (first == 0) return null;
        return new BeltArch(start, end, start.offset(first * dx, 1, first * dz), start.offset(last * dx, 1, last * dz));
    }

    /// Insert virtual high points into the ordinary ramp solver, not a
    /// second placement mode. The server still receives every paid step.
    static BeltRoute.Result trace(List<BlockPos> pins, List<Boolean> orders, boolean xFirst, Map<Integer, BeltArch> arches) {
        if (arches.isEmpty() || pins.size() < 2) return BeltRoute.trace(pins, orders, xFirst);
        var points = new ArrayList<BlockPos>();
        var axes = new ArrayList<Boolean>();
        points.add(pins.getFirst());
        for (int i = 1; i < pins.size(); ++i) {
            var a = arches.get(i);
            boolean x = i <= orders.size() ? orders.get(i - 1) : xFirst;
            if (a != null && a.start.equals(pins.get(i - 1)) && a.end.equals(pins.get(i))) {
                points.add(a.first);
                axes.add(x);
                if (!a.first.equals(a.last)) {
                    points.add(a.last);
                    axes.add(x);
                }
            }
            points.add(pins.get(i));
            axes.add(x);
        }
        return BeltRoute.trace(points, axes, xFirst);
    }
}
