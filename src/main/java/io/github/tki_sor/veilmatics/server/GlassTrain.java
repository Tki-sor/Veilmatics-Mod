package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.GlassRun;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.PRODUCT;

/// Follow the actual roller outlets, not every adjacent roller. Two close
/// parallel lanes are independent. A fan-in or return path isn't a way to
/// share the last ejector or deliver twice.
record GlassTrain(BlockPos end, BlockPos target, @Nullable BlockPos copper, int program, int coolers, Problem issue) {
    enum Problem { NONE, OFFLINE, BACK, LONG, JOIN, HELD, BRAKE, HEADS, BANDS }

    int water() { return GlassRun.water(GlassRun.rollers(program) + coolers); }

    private static @Nullable BlockState cell(ServerLevel level, BlockPos pos, ModuleRule.@Nullable Draft plan, boolean live) {
        if (plan != null) {
            var state = plan.planned(pos);
            return state == null ? Blocks.AIR.defaultBlockState() : state;
        }
        if (!live) return PowerCableBlock.loaded(level, pos);
        return PowerCableBlock.activePosition(level, pos) ? level.getBlockState(pos) : null;
    }

    static boolean feeds(ServerLevel level, BlockPos pos, BlockState state, Direction toward, ModuleRule.@Nullable Draft plan) {
        if (state.getBlock() instanceof AnnealingRollBlock)
            return state.getValue(AnnealingRollBlock.FACING) == toward;
        if(state.getBlock() instanceof GlassworksBlock.Mouth)return state.getValue(GlassworksBlock.Mouth.OUTLET)&&state.getValue(GlassworksBlock.Mouth.FACING)==toward;
        if (!(state.getBlock() instanceof GlassKilnBlock)) return false;
        var ports = plan == null ? MachinePorts.resolve(level, pos, state) : plan.plannedPorts(pos);
        return ports != null && ports.side(PRODUCT) == toward;
    }

    private static GlassTrain trouble(BlockPos at, Problem problem) {
        return new GlassTrain(at, at, null, problem.ordinal() << 25, 0, problem);
    }

    static GlassTrain read(ServerLevel level, BlockPos kiln, Direction exit) {
        return trace(level, kiln, exit, null, true);
    }

    /// A blueprint includes the rollers and their direction, not a stopped
    /// brake or a plate waiting in a hatch. Source and destination take the
    /// very same bends as an actual paid pour.
    static GlassTrain survey(ServerLevel level, BlockPos kiln, Direction exit, ModuleRule.@Nullable Draft plan) {
        return trace(level, kiln, exit, plan, false);
    }

    private static GlassTrain trace(ServerLevel level, BlockPos kiln, Direction exit,
                                    ModuleRule.@Nullable Draft plan, boolean live) {
        BlockPos end = kiln;
        int length = 0, path = 0, coolers=0;
        Direction outlet = exit;
        while (true) {
            var next = end.relative(outlet);
            var state = cell(level, next, plan, live);
            if (state == null) return trouble(next, Problem.OFFLINE);
            if (next.equals(kiln)) return trouble(next, Problem.BACK);
            if (outlet.getAxis().isHorizontal()) path |= outlet.get2DDataValue() << (2 * length);
            if (!(state.getBlock() instanceof AnnealingRollBlock)) {
                int program = GlassRun.shape(length, path) | Math.min(3,coolers) << 29;
                BlockPos copper = null;
                if (length > 0) for (var side : FluidPipeBlock.SIDES) {
                    if (side == outlet) continue;
                    var head = end.relative(side);
                    if (level.isOutsideBuildHeight(head)) continue;
                    var bearing = cell(level, head, plan, live);
                    if (bearing == null) return trouble(head, Problem.OFFLINE);
                    if (!WindingHeadBlock.pointsAt(bearing, side.getOpposite())) continue;
                    if (copper != null) return trouble(end, Problem.HEADS);
                    copper = head.relative(side);
                }
                return new GlassTrain(end, next, copper, copper == null ? program : program | GlassRun.MOLD, coolers, Problem.NONE);
            }
            if (length == GlassRun.LIMIT) return trouble(next, Problem.LONG);
            var facing = state.getValue(AnnealingRollBlock.FACING);
            if (!outlet.getAxis().isHorizontal() || facing == outlet.getOpposite())
                return trouble(next, Problem.BACK);
            for (var side : Direction.Plane.HORIZONTAL) {
                if (side == outlet.getOpposite()) continue;
                var adjacent = next.relative(side);
                var beside = cell(level, adjacent, plan, live);
                if (beside == null) return trouble(next, Problem.OFFLINE);
                if (feeds(level, adjacent, beside, side.getOpposite(), plan))
                    return trouble(next, Problem.JOIN);
            }
            if (live) {
                if (level.hasNeighborSignal(next)) return trouble(next, Problem.BRAKE);
                var roll = ProcessBuffer.get(level, next, false);
                if (roll == null) return trouble(next, Problem.OFFLINE);
                if (roll.hatch != null && roll.hatch.loadedProduct()) return trouble(next, Problem.HELD);
            }
            // Only the installed table can use this chamber. A dead end, a
            // canopy on the kiln, or a capped flue buys no water saving.
            if (plan != null || state.getValue(AnnealingRollBlock.HOOD)) {
                var hood = cell(level,next.above(),plan,live);
                if (hood != null && hood.getBlock() instanceof CoolingHoodBlock) {
                    if (DraughtDuctBlock.vents(next.above(),p -> {
                        if (plan != null && plan.planned(p) != null) return plan.planned(p);
                        return live ? cell(level,p,null,true) : PowerCableBlock.loaded(level,p);
                    })) coolers++;
                }
            }
            length++;
            end = next;
            outlet = facing;
        }
    }
}
