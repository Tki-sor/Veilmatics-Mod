package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.GlassRun;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.PRODUCT;

/// Follow the actual roller outlets, not every adjacent roller. Two close
/// parallel lanes are independent. A fan-in or return path isn't a way to
/// share the last ejector or deliver twice.
record GlassTrain(BlockPos end, BlockPos target, int program, Problem issue) {
    enum Problem { NONE, OFFLINE, BACK, LONG, JOIN, HELD, BRAKE }

    int water() { return GlassRun.water(GlassRun.rollers(program)); }

    private static boolean loaded(ServerLevel level, BlockPos pos) {
        return PowerCableBlock.activePosition(level, pos);
    }

    private static boolean feeds(ServerLevel level, BlockPos pos, BlockState state, Direction toward) {
        if (state.getBlock() instanceof AnnealingRollBlock)
            return state.getValue(AnnealingRollBlock.FACING) == toward;
        return state.getBlock() instanceof GlassKilnBlock
                && MachinePorts.resolve(level, pos, state).side(PRODUCT) == toward;
    }

    private static GlassTrain trouble(BlockPos at, Problem problem) {
        return new GlassTrain(at, at, problem.ordinal() << 25, problem);
    }

    static GlassTrain read(ServerLevel level, BlockPos kiln, Direction exit) {
        BlockPos end = kiln;
        int length = 0, path = 0;
        Direction outlet = exit;
        while (true) {
            var next = end.relative(outlet);
            if (!loaded(level, next)) return trouble(next, Problem.OFFLINE);
            var state = level.getBlockState(next);
            if (next.equals(kiln)) return trouble(next, Problem.BACK);
            if (outlet.getAxis().isHorizontal()) path |= outlet.get2DDataValue() << (2 * length);
            if (!(state.getBlock() instanceof AnnealingRollBlock))
                return new GlassTrain(end, next, GlassRun.shape(length, path), Problem.NONE);
            if (length == GlassRun.LIMIT) return trouble(next, Problem.LONG);
            var facing = state.getValue(AnnealingRollBlock.FACING);
            if (!outlet.getAxis().isHorizontal() || facing == outlet.getOpposite())
                return trouble(next, Problem.BACK);
            for (var side : Direction.Plane.HORIZONTAL) {
                if (side == outlet.getOpposite()) continue;
                var adjacent = next.relative(side);
                if (!loaded(level, adjacent)) return trouble(next, Problem.OFFLINE);
                if (feeds(level, adjacent, level.getBlockState(adjacent), side.getOpposite()))
                    return trouble(next, Problem.JOIN);
            }
            if (level.hasNeighborSignal(next)) return trouble(next, Problem.BRAKE);
            var roll = ProcessBuffer.get(level, next, false);
            if (roll == null) return trouble(next, Problem.OFFLINE);
            if (roll.hatch != null && roll.hatch.loadedProduct()) return trouble(next, Problem.HELD);
            length++;
            end = next;
            outlet = facing;
        }
    }
}
