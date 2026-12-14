package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;

public final class BuildRouteTest {
    private BuildRouteTest() {}

    public static void main(String[] args) {
        BlockPos o = BlockPos.ZERO;
        check(BuildRoute.trace(List.of(), true, 1).cells().isEmpty(), "空路径");
        var mutable = new BlockPos.MutableBlockPos(0, 0, 0);
        var single = BuildRoute.trace(List.of(mutable), true, 8);
        mutable.set(1, 1, 1);
        check(single.cells().equals(List.of(o)), "起点快照");
        for (int spacing : new int[]{0, -1, 9}) {
            try {
                BuildRoute.trace(List.of(o), true, spacing);
                throw new AssertionError("非法间距");
            } catch (IllegalArgumentException expected) {
                // 预期拒绝。
            }
        }
        var end = new BlockPos(-2, 2, 2);
        check(BuildRoute.trace(List.of(o, end), true, 1).cells().equals(List.of(
                o, o.west(), o.west().above(), o.west(2).above(), o.west(2).above().south(),
                end.north(), end)), "跨层绕角");
        check(BuildRoute.trace(List.of(o, o.below(7)), false, 3).cells()
                .equals(List.of(o, o.below(3), o.below(6))), "纯竖线和尾格");
        check(BuildRoute.trace(List.of(o, o.east(), o.east(), o.east().south(4)), false, 3)
                .cells().equals(List.of(o, o.east().south(2))), "接点连续采样");
        check(BuildRoute.trace(List.of(o, o.east(3), o, o.north(2)), true, 2)
                .cells().equals(List.of(o, o.east(2), o.north(2))), "折返去重");
        check(BuildRoute.trace(List.of(o, o.east(3), o), true, 4)
                .cells().equals(List.of(o, o.east(2))), "首次经过未采样的格子可以回折命中");
        var corner = o.east().south();
        check(BuildRoute.trace(List.of(o, corner, corner.east().south()), List.of(true), false, 1)
                .cells().equals(List.of(o, o.east(), corner, corner.south(), corner.south().east())),
                "固定段保留方向，末段采用当前方向");
        limits();
        properties();
    }

    private static void limits() {
        var o = BlockPos.ZERO;
        var exact = BuildRoute.trace(List.of(o, o.east(127), o.east(127)), true, 1);
        check(!exact.overflow() && exact.cells().size() == 128, "恰好满额");
        var over = BuildRoute.trace(List.of(o, o.east(128)), true, 1);
        check(over.overflow() && over.cells().equals(exact.cells()), "超一格");
        check(BuildRoute.trace(List.of(o, o.east(64), o), false, 8).overflow(), "回折仍计限");
        int min = Integer.MIN_VALUE, max = Integer.MAX_VALUE;
        var first = new BlockPos(min, max, min);
        var huge = BuildRoute.trace(List.of(first, new BlockPos(max, min, max)), false, 8);
        check(huge.overflow() && huge.cells().size() == 16
                && huge.cells().getLast().equals(first.offset(0, -40, 80)), "极端坐标有限预览");
    }

    private static void properties() {
        var start = new BlockPos(-3, -2, -1);
        for (boolean xFirst : new boolean[]{false, true}) {
            for (int x = -5; x <= 5; x++) {
                for (int y = -7; y <= 7; y++) {
                    for (int z = -5; z <= 5; z++) {
                        var end = start.offset(x, y, z);
                        var anchors = List.of(start, end);
                        var path = BuildRoute.trace(anchors, xFirst, 1).cells();
                        int length = start.distManhattan(end);
                        check(path.size() == length + 1 && path.getFirst().equals(start)
                                && path.getLast().equals(end), "最短路与端点");
                        var reverse = BuildRoute.trace(List.of(end, start), !xFirst, 1).cells();
                        check(reverse.equals(path.reversed()), "反向对称");
                        for (int i = 1; i <= length; i++) {
                            var p = path.get(i);
                            check(p.distManhattan(path.get(i - 1)) == 1, "六邻接");
                            check(Math.abs((p.getY() - start.getY()) * length - y * i) * 2 <= length,
                                    "高度误差不超过半格");
                            check(xFirst ? p.getX() == end.getX() || p.getZ() == start.getZ()
                                    : p.getZ() == end.getZ() || p.getX() == start.getX(), "绕角方向");
                        }
                        for (int spacing = 2; spacing <= 8; spacing++) {
                            var expected = new ArrayList<BlockPos>();
                            for (int i = 0; i <= length; i += spacing) expected.add(path.get(i));
                            check(BuildRoute.trace(anchors, xFirst, spacing).cells().equals(expected), "采样");
                        }
                    }
                }
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
