package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.BeltLayout.Step;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.jspecify.annotations.Nullable;

/// Find a free-standing run, in either orientation. A bend has to aim at
/// its old incoming neighbour; flipping all the facings by 180° is wrong.
/// This is a survey of public block states, never a traversal of inventories.
public final class BeltTurn {
    public static final int LIMIT = 32;
    public enum Fault { READY, EMPTY, LOADED, TOOL, FORK, LOOP, LONG, GRADE, CORNER, END, MISSING,
        MARK, RANGE, PROTECTED, STALE, WAIT }

    public record Route(List<Step> before, List<Step> after, int docks, Fault fault, BlockPos spot) {
        public int high() {
            int y = spot.getY();
            for (var step : before) y = Math.max(y, step.pos().getY() + (step.grade() == Slope.FLAT ? 0 : 1));
            return y;
        }

        public int upgrades() {
            int count = 0;
            for (var step : before) if (step.fast()) count++;
            return count;
        }

        public boolean reversible() { return fault == Fault.READY; }
    }

    /// Grade reversal keeps the same lower cell and the same physical
    /// pitch. Only a corner can change its horizontal axis.
    static List<Step> flip(List<Step> before) {
        var result = new ArrayList<Step>(before.size());
        for (int i = before.size() - 1; i >= 0; i--) {
            var step = before.get(i);
            var face = before.get(Math.max(0, i - 1)).exit().getOpposite();
            var grade = switch (step.grade()) {
                case FLAT -> Slope.FLAT;
                case UP -> Slope.DOWN;
                case DOWN -> Slope.UP;
            };
            result.add(new Step(step.pos(), face, grade, true, step.fast()));
        }
        return List.copyOf(result);
    }

    public static Route survey(Level level, BlockPos focus) {
        try {
            var scanner = new BeltTurn(level);
            var original = scanner.walk(focus);
            var first = original.getFirst();
            var last = original.getLast();
            var changed = flip(original);
            // A side-loaded final corner would face a third bay after
            // reversal and could silently start pulling unrelated stock.
            if (!changed.getFirst().inlet().equals(last.outlet())) throw new Stop(Fault.CORNER, last.pos());
            int docks = scanner.dock(first.inlet()) | scanner.dock(last.outlet()) << 1;
            for (var step : changed) scanner.replacements.put(step.pos(), step.state());
            // Check the *proposed* topology too. Before and after must use
            // precisely the same physical span, with the same two mouths.
            if (!scanner.walk(focus).equals(changed)) throw new Stop(Fault.FORK, focus);
            return new Route(original, changed, docks, Fault.READY, focus.immutable());
        } catch (Stop fault) {
            return new Route(List.of(), List.of(), 0, fault.why, fault.at);
        }
    }

    private static final class Stop extends RuntimeException {
        final Fault why;
        final BlockPos at;

        Stop(Fault why, BlockPos at) {
            super(null, null, false, false);
            this.why = why;
            this.at = at.immutable();
        }
    }

    private final Level level;
    private final Map<BlockPos, BlockState> replacements = new HashMap<>();

    private BeltTurn(Level level) { this.level = level; }

    private BlockState state(BlockPos pos) {
        var proposed = replacements.get(pos);
        if (proposed != null) return proposed;
        if (!BeltLayout.present(level, pos)) throw new Stop(Fault.MISSING, pos);
        return level.getBlockState(pos);
    }

    private int dock(BlockPos pos) {
        var block = state(pos);
        if (block.isAir()) return 0;
        // A large chest can expose a second bay outside the inspected span.
        // The operator can isolate a single bay before changing its role.
        if (TransportBlockEntity.storeMouth(block)
                && block.getValueOrElse(BlockStateProperties.CHEST_TYPE, ChestType.SINGLE) == ChestType.SINGLE)
            return 1;
        throw new Stop(Fault.END, pos);
    }

    private static boolean belt(BlockState block) { return block.getBlock() instanceof TransportBlock.Belt; }

    private static boolean device(BlockState block) {
        return !belt(block) && !TransportBlockEntity.storeMouth(block)
                && (block.hasBlockEntity() || block.getBlock() instanceof TransportBlock);
    }

    private Step read(BlockPos pos) {
        var block = state(pos);
        if (!belt(block)) throw new Stop(Fault.EMPTY, pos);
        if (block.getValue(TransportBlock.OCCUPIED)) throw new Stop(Fault.LOADED, pos);
        var cap = state(pos.above());
        // A separate bridge can cross this belt vertically. Its own
        // direction is never followed or touched by the lower job.
        if (device(cap) || device(state(pos.below()))) throw new Stop(Fault.TOOL, pos);
        if (ConveyorGeometry.slope(block) != Slope.FLAT && !cap.isAir())
            throw new Stop(Fault.GRADE, pos);
        return Step.read(pos, block, true);
    }

    private @Nullable BlockPos before(Step step) {
        BlockPos found = null;
        var entry = step.grade() == Slope.DOWN ? step.pos().above() : step.pos();
        for (var side : Direction.Plane.HORIZONTAL) {
            var at = entry.relative(side);
            var near = state(at);
            if (device(near)) throw new Stop(Fault.TOOL, step.pos());
            boolean upper = belt(near) && ConveyorGeometry.slope(near) != Slope.UP;
            if (!upper) {
                at = at.below();
                near = state(at);
                if (!belt(near) || ConveyorGeometry.slope(near) != Slope.UP) continue;
            }
            if (TransportBlock.output(near) != side.getOpposite()) continue;
            if (found != null) throw new Stop(Fault.FORK, step.pos());
            found = at;
        }
        if (found != null && !found.equals(step.inlet()) && TransportBlockEntity.storeMouth(state(step.inlet())))
            throw new Stop(Fault.FORK, step.pos());
        return found;
    }

    private @Nullable BlockPos next(Step step) {
        var to = step.outlet();
        var target = state(to);
        if (belt(target)) return to;
        if (target.isAir()) {
            var down = state(to.below());
            if (belt(down) && ConveyorGeometry.slope(down) == Slope.DOWN) return to.below();
        }
        return null;
    }

    private List<Step> walk(BlockPos focus) {
        var used = new HashSet<BlockPos>();
        var start = focus;
        while (true) {
            if (!used.add(start)) throw new Stop(Fault.LOOP, start);
            if (used.size() > LIMIT) throw new Stop(Fault.LONG, start);
            var prev = before(read(start));
            if (prev == null) break;
            start = prev;
        }
        used.clear();
        var steps = new ArrayList<Step>();
        for (BlockPos cursor = start; cursor != null;) {
            if (!used.add(cursor)) throw new Stop(Fault.LOOP, cursor);
            if (steps.size() == LIMIT) throw new Stop(Fault.LONG, cursor);
            var step = read(cursor);
            if (!steps.isEmpty() && !steps.getLast().pos().equals(before(step))) throw new Stop(Fault.FORK, cursor);
            steps.add(step);
            cursor = next(step);
        }
        if (!used.contains(focus)) throw new Stop(Fault.FORK, focus);
        var issue = BeltLayout.geometry(steps);
        if (issue.index() >= 0) throw new Stop(Fault.GRADE, steps.get(issue.index()).pos());
        return List.copyOf(steps);
    }
}
