package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// The local, visible tail of an intake. This reads only the installed glass and its physical
/// couplings, never a server inventory or inferred direction of flow. Stop at a branch: an idle
/// neighbour or a capped bypass on a different line is not evidence of a broken supply.
public final class IntakeCheck {
    private static final Direction[] SIDES = Direction.values();

    private IntakeCheck() {}

    public record Break(BlockPos end, BlockPos at, Direction toward, boolean capped) {}

    private static boolean coupled(BlockState state, Direction face) {
        return state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face));
    }

    /// A single attached pipe is unambiguous even when the machine has been turned or replumbed.
    /// A split intake (such as a dual-fluid casting machine) should be inspected one line at a time.
    public static @Nullable Break inspect(Level level, BlockPos machine) {
        Direction forward = null;
        for (var side : SIDES) {
            var pos = machine.relative(side);
            var part = PowerCableBlock.loaded(level, pos);
            if (part == null) return null;
            if (FluidPipeBlock.coupled(part, side.getOpposite())) {
                if (forward != null) return null;
                forward = side;
            }
        }
        if (forward == null) return null;
        var pos = machine.relative(forward);
        for (int length = 0; length < FluidLine.MAX_PIPES; ++length) {
            var part = PowerCableBlock.loaded(level, pos);
            if (part == null) return null;
            if (part.getBlock() instanceof SaddlePipeBlock) {
                if (!FluidPipeBlock.coupled(part, forward.getOpposite())) return null;
                if (!coupled(part, forward)) return inspectEnd(level, pos, part, forward);
                pos = pos.relative(forward);
                continue;
            }
            if (part.getBlock() instanceof ShuttleValveBlock) {
                Direction back = forward.getOpposite();
                if ((ShuttleValveBlock.sockets(part) & (1 << back.ordinal())) == 0) return null;
                int through = ShuttleValveBlock.passage(part);
                if ((through & (1 << back.ordinal())) == 0) return new Break(pos.relative(back), pos, forward, true);
                forward = SIDES[Integer.numberOfTrailingZeros(through & ~(1 << back.ordinal()))];
                pos = pos.relative(forward);
                continue;
            }
            if (!(part.getBlock() instanceof FluidPipeBlock) || !coupled(part, forward.getOpposite())) return null;
            Direction next = null;
            for (var side : SIDES) {
                if (side == forward.getOpposite() || !coupled(part, side)) continue;
                if (next != null) return null;
                next = side;
            }
            if (next == null) return inspectEnd(level, pos, part, forward);
            forward = next;
            pos = pos.relative(next);
        }
        return null;
    }

    private static @Nullable Break inspectEnd(Level level, BlockPos pos, BlockState part, Direction forward) {
        var at = pos.relative(forward);
        var adjacent = PowerCableBlock.loaded(level, at);
        if (adjacent == null) return null;
        boolean open = part.getBlock() instanceof SaddlePipeBlock || part.getValue(FluidPipeBlock.JOINT).passes(forward);
        if (adjacent.getBlock() instanceof SaddlePipeBlock) {
            return !open && forward.getAxis().isHorizontal() ? new Break(pos, pos, forward, true) : null;
        }
        if (adjacent.getBlock() instanceof FluidPipeBlock) {
            if (!open || !adjacent.getValue(FluidPipeBlock.JOINT).passes(forward.getOpposite()))
                return new Break(pos, open ? at : pos, forward, true);
            return null;
        }
        if (!open || !adjacent.isAir()) return null;
        var beyond = at.relative(forward);
        var far = PowerCableBlock.loaded(level, beyond);
        if (far == null) return null;
        // Both open ends must lie on the same axis, with glass continuing beyond the gap.
        if (!FluidPipeBlock.coupled(far, forward)) return null;
        if (far.getBlock() instanceof FluidPipeBlock && !far.getValue(FluidPipeBlock.JOINT).passes(forward.getOpposite()))
            return null;
        return new Break(pos, at, forward, false);
    }
}
