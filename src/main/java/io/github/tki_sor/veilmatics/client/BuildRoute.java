package io.github.tki_sor.veilmatics.client;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;

/** 多层折线路径。预览和提交共用同一条路径。 */
public final class BuildRoute {
    public static final int MAX_CELLS = 128;
    public static final int MAX_SPACING = 8;

    private BuildRoute() {}

    /** overflow 时 cells 仅供预览，禁止提交。 */
    public record Result(List<BlockPos> cells, boolean overflow) {}

    /**
     * 每段水平投影按 X→Z 或 Z→X 行走。按曼哈顿步数线性插值高度，
     * 取最近整数（正好半格时取较低层）。高度变化时只走竖步，否则只走水平步。
     * 起点为第 0 步，折点不重计，回折仍消耗步数。先按间距采样，再按首次命中顺序去重。
     * 上限包含起点，作用于采样前的路径。
     */
    public static Result trace(List<BlockPos> anchors, boolean xFirst, int spacing) {
        return trace(anchors, List.of(), xFirst, spacing);
    }

    /** axes 按段记录已固定的绕角方向，未指定的段沿用当前方向。 */
    public static Result trace(List<BlockPos> anchors, List<Boolean> axes, boolean xFirst, int spacing) {
        return trace(anchors, axes, xFirst, spacing, null);
    }

    // Notify before deduplication. A pipe can cross its own path twice in separate bores.
    static Result trace(List<BlockPos> anchors, List<Boolean> axes, boolean xFirst, int spacing,
                        BiConsumer<BlockPos, BlockPos> onStep) {
        var directions = axes.iterator();
        if (spacing < 1 || spacing > MAX_SPACING) {
            throw new IllegalArgumentException("spacing must be in 1.." + MAX_SPACING);
        }
        var points = anchors.iterator();
        if (!points.hasNext()) return new Result(List.of(), false);

        BlockPos pos = points.next().immutable();
        var cells = new LinkedHashSet<BlockPos>();
        cells.add(pos);
        int walked = 0;
        while (points.hasNext()) {
            boolean alongX = directions.hasNext() ? directions.next() : xFirst;
            BlockPos end = points.next();
            long dx = (long) end.getX() - pos.getX();
            long dy = (long) end.getY() - pos.getY();
            long dz = (long) end.getZ() - pos.getZ();
            long length = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
            int startY = pos.getY();
            long bias = (length - (dy > 0 ? 1 : 0)) / 2;
            for (int step = 1; step <= length; step++) {
                if (++walked >= MAX_CELLS) return new Result(List.copyOf(cells), true);
                var before = pos;
                long height = (step * Math.abs(dy) + bias) / length;
                if (startY + Long.signum(dy) * height != pos.getY()) {
                    pos = pos.offset(0, Long.signum(dy), 0);
                } else if (alongX ? pos.getX() != end.getX() : pos.getZ() == end.getZ()) {
                    pos = pos.offset(Long.signum(dx), 0, 0);
                } else {
                    pos = pos.offset(0, 0, Long.signum(dz));
                }
                if (onStep != null) onStep.accept(before, pos);
                if (walked % spacing == 0) cells.add(pos);
            }
        }
        return new Result(List.copyOf(cells), false);
    }
}
