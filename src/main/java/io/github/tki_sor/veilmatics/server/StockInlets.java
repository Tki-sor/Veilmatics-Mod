package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.BELT;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CHUTE;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// The same incoming lips serve the warehouse's physical count and the
/// player's probe. The client gets geometry, never inventory access.
public abstract class StockInlets<W extends Level> {
    protected static final int LIMIT = 4 * DemandFeederEntity.REACH;

    protected abstract boolean segment(W level, BlockPos pos, Direction flow, boolean up, boolean here, int depth);

    protected static boolean pointsAlong(BlockState state, Direction flow, boolean up) {
        if (flow == Direction.UP) return SupplyLine.straightLift(state);
        if (flow == Direction.DOWN) return state.is(CHUTE.get());
        return state.is(BELT.get()) && TransportBlock.output(state) == flow
                && (ConveyorGeometry.slope(state) == TransportBlock.Slope.UP) == up;
    }

    /// Standard belts have exactly one outgoing edge. Following their
    /// predecessors from disjoint bins therefore visits each tile at most
    /// once, including a Y junction. Don't cross processors or diverters.
    protected final boolean scan(W level, BlockPos pos, @Nullable BlockState receiver, boolean here, int depth) {
        boolean down = receiver != null && ConveyorGeometry.slope(receiver) == TransportBlock.Slope.DOWN;
        var inlet = down ? pos.above() : pos;
        if (down && !level.isEmptyBlock(inlet)) return true;
        // A lift may enter the bottom of the stock bin, another shaft,
        // a flat belt or the heel of a rise. Its path is still unique.
        if (!down && (receiver == null || ConveyorGeometry.admits(receiver, Direction.UP, false, true))
                && !segment(level, pos.below(), Direction.UP, false, here, depth)) return false;
        // A chute meets the bin or flat deck immediately below, never an
        // empty ramp mouth. Count packages already there even if paused.
        if (!down && (receiver == null || ConveyorGeometry.admits(receiver, Direction.DOWN, false, false))
                && !segment(level, pos.above(), Direction.DOWN, false, here, depth)) return false;
        for (var side : Direction.Plane.HORIZONTAL) {
            var flow = side.getOpposite();
            if (receiver != null && !ConveyorGeometry.admits(receiver, flow, down, false)) continue;
            var at = inlet.relative(side);
            if (!segment(level, at, flow, false, here, depth)
                    || !segment(level, at.below(), flow, true, here, depth)) return false;
        }
        return true;
    }
}
