package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ShuttleDockBlock;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;

/// Forecast only. The builder sends normal BlockItem interactions to visible
/// supports, in travel order. Vanilla picks the final shape from neighbours.
final class RailSketch {
    private final BlockState[] pieces;
    private GaugeLine.Mark issue;
    private int kept;
    private int corners;
    private int grades;
    private int stations;

    static boolean accepts(ItemStack material) {
        return material.is(Items.RAIL) || material.is(Items.POWERED_RAIL) || material.is(Items.DETECTOR_RAIL);
    }

    static boolean accepts(Block block) {
        return block == Blocks.RAIL || block == Blocks.POWERED_RAIL || block == Blocks.DETECTOR_RAIL;
    }

    static boolean bed(ClientLevel level, BlockPos pos) {
        if (level == null || !WorkshopPicking.loaded(level, pos)) return false;
        var state = level.getBlockState(pos);
        return (state.canBeReplaced() || accepts(state.getBlock())) && Block.canSupportRigidBlock(level, pos.below());
    }

    static RailShape shape(BlockState state) {
        return state.getValue(((BaseRailBlock) state.getBlock()).getShapeProperty());
    }

    private void fault(int index, GaugeLine.Fault why) {
        if (!issue.blocked()) issue = new GaugeLine.Mark(index, why);
    }

    RailSketch(ClientLevel level, List<BlockPos> path, Block material, GaugeLine.Mark geometry,
               List<WorkshopPlan.Cell> blueprint) {
        issue = geometry;
        pieces = new BlockState[path.size()];
        var ribbon = new HashSet<>(path);
        for (int i = 0; i < path.size(); i++) {
            var p = path.get(i);
            var live = WorkshopPicking.loaded(level, p) ? level.getBlockState(p) : null;
            boolean existing = live != null && accepts(live.getBlock());
            var piece = existing ? live : material.defaultBlockState();
            var desired = path.size() == 1 ? shape(piece) : GaugeLine.shape(path, i);
            if (existing) kept++;
            if (GaugeLine.turn(path, i)) {
                corners++;
                if (!piece.is(Blocks.RAIL)) fault(i, GaugeLine.Fault.BEND);
            }
            if (desired.isSlope()) grades++;
            if (!blueprint.isEmpty() && blueprint.get(i).state().getBlock() != piece.getBlock())
                fault(i, GaugeLine.Fault.CHANGED);
            var direction = ((BaseRailBlock) piece.getBlock()).getShapeProperty();
            pieces[i] = direction.getPossibleValues().contains(desired) ? piece.setValue(direction, desired) : piece;
            if (live == null || issue.blocked()) continue;
            if (!Block.canSupportRigidBlock(level, p.below())) fault(i, GaugeLine.Fault.DECK);
            if (!existing && !live.canBeReplaced()) fault(i, GaugeLine.Fault.DECK);
            var previous = i == 0 ? null : path.get(i - 1);
            var next = i + 1 < path.size() ? path.get(i + 1) : null;
            // Don't divert a neighbouring railway (including a graded one).
            // A single collinear rail beyond an endpoint is a continuation.
            for (var side : Direction.Plane.HORIZONTAL) {
                var q = p.relative(side);
                if (!WorkshopPicking.loaded(level, q)) {
                    fault(i, GaugeLine.Fault.DECK);
                    continue;
                }
                var b = level.getBlockState(q);
                if (b.is(ContentRegistry.SHUTTLE_DOCK.get())
                        && b.getValue(ShuttleDockBlock.FACING) == side.getOpposite()
                        && level.getBlockState(q.above()).is(ContentRegistry.WAYSIDE_LOADER.get())) {
                    if (!piece.is(Blocks.DETECTOR_RAIL)
                            || desired != (side.getAxis() == Direction.Axis.X ? RailShape.NORTH_SOUTH : RailShape.EAST_WEST))
                        fault(i, GaugeLine.Fault.DETECTOR);
                    else stations++;
                }
                for (int step = -1; step <= 1; step++) {
                    var other = q.above(step);
                    if (ribbon.contains(other)) continue;
                    var neighbour = step == 0 ? b : level.getBlockState(other);
                    if (!(neighbour.getBlock() instanceof BaseRailBlock)) continue;
                    var end = previous == null ? next : next == null ? previous : null;
                    if (end == null || step != 0 || GaugeLine.side(p, end) != side.getOpposite())
                        fault(i, GaugeLine.Fault.SWITCH);
                }
            }
            // The first loose rail may still wear the player's yaw. Once
            // both neighbours have arrived, a mismatch is a real switch.
            if (existing && previous != null && next != null && shape(piece) != desired
                    && WorkshopPicking.loaded(level, previous) && WorkshopPicking.loaded(level, next)
                    && level.getBlockState(previous).getBlock() instanceof BaseRailBlock
                    && level.getBlockState(next).getBlock() instanceof BaseRailBlock)
                fault(i, GaugeLine.Fault.CHANGED);
        }
    }

    BlockState piece(int index) { return pieces[index]; }
    boolean invalid() { return issue.blocked(); }
    boolean blocked(int i) { return issue.index() == i; }
    Component title() {
        return Component.translatable("hud.veilmatics.track.ribbon", pieces.length, grades, corners);
    }
    Component hint() {
        if (invalid()) return Component.translatable("hud.veilmatics.track." + issue.fault().name().toLowerCase(Locale.ROOT),
                issue.index() + 1).copy().withColor(0xffb56b);
        if (stations > 0) return Component.translatable("hud.veilmatics.track.berths", stations, pieces.length - kept);
        return Component.translatable("hud.veilmatics.track.seams", kept, pieces.length - kept);
    }
}
