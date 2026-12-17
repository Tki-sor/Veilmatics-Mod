package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import io.github.tki_sor.veilmatics.simulation.HoistChain;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/// The two pins describe material flow, not the position or heading of an avatar.
/// An entry owns the lower half of a descent; an exit owns the lower half of an ascent.
public final class BeltLayout {
    private BeltLayout() {}

    public static final int LIMIT = 128;
    public enum Fault {
        NONE, REVERSED, HEADROOM, RAMP, DUPLICATE, OUTPUT, INPUT, CLOSED, OCCUPIED, STALE, BLOCKED, CROSSING, HOIST
    }
    public record Issue(Fault reason, int index) {
        public static final Issue CLEAR = new Issue(Fault.NONE, -1);
    }

    public record Step(BlockPos pos, Direction exit, Slope grade, boolean built, boolean fast) {
        public static Step read(BlockPos pos, BlockState state, boolean built) {
            return new Step(pos.immutable(), TransportBlock.output(state), ConveyorGeometry.slope(state),
                    built, built && state.getValue(TransportBlock.UPGRADED));
        }

        public BlockState state() {
            return ContentRegistry.BELT.get().defaultBlockState()
                    .setValue(TransportBlock.FACING, exit).setValue(TransportBlock.SLOPE, grade)
                    .setValue(TransportBlock.UPGRADED, fast);
        }

        public BlockPos outlet() { return ConveyorGeometry.outlet(pos, exit, grade); }
        public BlockPos inlet() { return pos.relative(exit.getOpposite()).above(grade == Slope.DOWN ? 1 : 0); }
        private int code() { return exit.get2DDataValue() | grade.ordinal() << 2 | (built ? 16 : 0) | (fast ? 32 : 0); }
    }

    public static byte[] encode(List<Step> steps) {
        if (steps.isEmpty() || steps.size() > LIMIT) throw new IllegalArgumentException("Belt run");
        byte[] turns = new byte[steps.size()];
        for (int i = 0; i < turns.length; i++) turns[i] = (byte) steps.get(i).code();
        return turns;
    }

    /// Each next position is determined by the predecessor's exit and the two grades.
    /// No arbitrary position list, jump, client block id, speed upgrade or inventory on the wire.
    public static List<Step> decode(BlockPos start, byte[] turns) {
        if (turns.length == 0 || turns.length > LIMIT) return List.of();
        Step[] steps = new Step[turns.length];
        for (int i = 0; i < turns.length; i++) {
            int b = turns[i] & 255;
            if (b >= 64 || (b & 48) == 32 || (b & 12) == 12) return List.of();
            Slope slope = switch (b & 12) { case 4 -> Slope.UP; case 8 -> Slope.DOWN; default -> Slope.FLAT; };
            var pos = i == 0 ? start.immutable() : steps[i - 1].outlet().below(slope == Slope.DOWN ? 1 : 0);
            steps[i] = new Step(pos, Direction.from2DDataValue(b & 3), slope, (b & 16) != 0, (b & 32) != 0);
        }
        return List.of(steps);
    }

    public static Issue geometry(List<Step> steps) {
        if (steps.isEmpty() || steps.size() > LIMIT) return new Issue(Fault.RAMP, 0);
        var used = new HashSet<BlockPos>();
        for (int i = 0; i < steps.size(); i++) {
            var step = steps.get(i);
            if (!step.exit().getAxis().isHorizontal() || !step.built() && step.fast()) return new Issue(Fault.STALE, i);
            if (!used.add(step.pos()) || step.grade() != Slope.FLAT && !used.add(step.pos().above()))
                return new Issue(Fault.DUPLICATE, i);
            if (i == 0) continue;
            var prev = steps.get(i-1);
            if (prev.exit() == step.exit().getOpposite()) return new Issue(Fault.REVERSED, i);
            if (step.grade() != Slope.FLAT && prev.exit() != step.exit()
                    || prev.grade() == Slope.UP && step.grade() == Slope.DOWN
                    || !prev.outlet().equals(step.pos().above(step.grade() == Slope.DOWN ? 1 : 0)))
                return new Issue(Fault.RAMP, i);
        }
        return Issue.CLEAR;
    }

    public static boolean present(Level level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos) && level.hasChunkAt(pos);
    }

    /// Preserve the travelling jaw's air space, including the longer
    /// stroke below a marked delivery station. Its actual storage seat
    /// is not airspace. Never query a neighbouring chunk or a container.
    static boolean inHoistWay(Level level, BlockPos top) {
        var probe = top.mutable();
        for (int d = 1; d < HoistChain.DEEP; ++d) {
            probe.move(Direction.UP);
            if (!level.isInWorldBounds(probe)) break;
            var block = level.getBlockState(probe).getBlock();
            if (block instanceof BridgeCraneBlock && d == 1) return true;
            if (!(block instanceof CraneRailBlock)) continue;
            if (d == 1 || d < CraneStopBlock.depth(level.getBlockState(probe.above()))) return true;
        }
        return false;
    }

    /// Only check static fit. Reach, visibility, inventory and protection are checked AGAIN
    /// by the ordinary per-block use packet, not simulated by the blueprint.
    public static Fault fit(Level level, Step step) {
        var pos = step.pos();
        if (!present(level, pos)) return Fault.STALE;
        var live = level.getBlockState(pos);
        if (step.grade() != Slope.FLAT && (!level.isInWorldBounds(pos.above()) || !level.isEmptyBlock(pos.above()))
                || ConveyorGeometry.slope(level.getBlockState(pos.below())) != Slope.FLAT)
            return Fault.HEADROOM;
        if (live.is(ContentRegistry.BELT.get())) {
            if (TransportBlock.output(live).getAxis() != step.exit().getAxis()) return Fault.CROSSING;
            if (TransportBlock.output(live) != step.exit()) return Fault.REVERSED;
            if (ConveyorGeometry.slope(live) != step.grade()) return Fault.RAMP;
            if (!step.built() || live.getValue(TransportBlock.UPGRADED) != step.fast()) return Fault.STALE;
        } else if (step.built()) return Fault.STALE;
        else if (!live.canBeReplaced() && !(step.grade() == Slope.FLAT && BeltLoom.canCover(level, pos)))
            return Fault.OCCUPIED;
        else if (inHoistWay(level, step.grade() == Slope.FLAT ? pos : pos.above())) return Fault.HOIST;
        return Fault.NONE;
    }
}
