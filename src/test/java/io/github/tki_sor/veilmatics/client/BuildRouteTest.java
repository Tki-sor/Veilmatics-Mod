package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.WorkshopPlan.Cell;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Status;
import io.github.tki_sor.veilmatics.server.BeltLayout;
import io.github.tki_sor.veilmatics.server.BeltLayout.Step;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public final class BuildRouteTest {
    private BuildRouteTest() {}

    public static void main(String[] args) {
        GaugeLineTest.run();
        risers();
        crossings();
        pipeBudget();
        check(LoomSketch.canApply(true,true,0,2,0), "Joining installed fittings does not require new material");
        check(!LoomSketch.canApply(true,true,0,0,99), "Do not submit unchanged runs");
        check(!LoomSketch.canApply(true,true,2,2,1), "Refits do not waive materials for new lengths");
        check(!LoomSketch.canApply(true,false,0,2,0), "Refits still require reach");
        var wire = io.github.tki_sor.veilmatics.server.LoomPart.Kind.SIGNAL;
        var stock = LoomSketch.perService(kind -> kind == wire ? 2 : 30);
        var costs = LoomSketch.perService(kind -> kind == wire ? 3 : 0);
        var bare = LoomSketch.perService(kind -> 0);
        for (var kind : io.github.tki_sor.veilmatics.server.LoomPart.Kind.values()) {
            int k = kind.ordinal();
            check(bare.get(k) == 0, "Unused services have an accessible empty row");
            check((costs.get(k) > stock.get(k)) == (kind == wire), "Deficit belongs to the selected service only");
        }
        flyovers();
        materialDirection();
        var held = new BeltTip(new BlockPos(11, 77, -5), 418.25, 248.5);
        check(held.holds(77, 212, 101, true), "中键抓取指针不改变带尾");
        check(held.holds(77, 418.65, 248.1, false), "释放中键时的亚像素回差不加一段");
        check(!held.holds(77, 420, 248, false), "主动移动指针恢复续铺");
        check(!held.holds(78, 418.25, 248.5, true), "主动换层立即放开，不借旧层命中");
        check(!held.holds(77, Double.NaN, 0, false), "无效投影不得锁格");
        BlockPos o = BlockPos.ZERO;
        var drag = new BeltTip.Pull(3, o, 10, 20);
        check(!drag.spans(o, 100, 40), "同格内移动不另钉终点");
        check(!drag.spans(o.above(), 100, 40), "相同平面坐标只换施工层不构成坡道");
        check(!drag.spans(o.east(), 11, 21), "贴格边抖动仍是单击");
        check(!drag.spans(o.south(), Double.NaN, 21), "无效坐标不成跨");
        check(drag.spans(o.east(), 13, 20), "跨格拖动钉出料端");
        check(drag.spans(o.west(2).below(), 6, 20), "下坡可以钉点");
        check(drag.spans(o.north(2).above(), 10, 15), "上坡可以钉点");
        check(drag.bend(o, 50, 50) == drag && !drag.closes(o, 50, 50), "同格补 G 不锁单点");
        var turnPin = drag.bend(o.east(4).above(), 40, 12);
        check(turnPin.button() == drag.button() && turnPin.closes(turnPin.start(), 40, 12), "转角松手时锁定该点");
        check(!turnPin.closes(turnPin.start().south(), 41, 11), "二次起拖阈值从弯点算");
        check(turnPin.closes(turnPin.start().south(3).below(), 41, 28), "同一拖铺仍可跨层收尾");
        var pinned = List.of(o, o.east(3), o.east(5).north(2));
        check(BeltTip.bend(pinned, pinned.getLast()) == 1, "回到底栏后，最后跨折弯仍能编辑");
        check(BeltTip.bend(pinned, pinned.getLast().east()) == -1, "直行跨没有折弯动作");
        check(BeltTip.bend(pinned, pinned.getLast().south().west()) == 2, "只编辑正在画的跨");
        check(BeltTip.bend(List.of(o), o) == -1, "单格保持转向，不切轴");
        var curve = BuildRoute.trace(List.of(o, o.east(4).north(3)), true, 1).cells();
        var eye = Vec3.atCenterOf(o.north(2).above());
        Cell next = null;
        for (var pos : curve) next = Cell.choose(next, new Cell(pos, null, Status.READY), eye, true);
        check(curve.size() == 8 && next.pos().equals(o.east(4)), "八格弯道优先铺最远的拐角");
        var first = new Cell(o, null, Status.READY);
        check(Cell.choose(null, first, eye, false) == first, "普通设备从首个可放格开始补建");
        check(Cell.choose(first, next, eye, false) == first, "普通方块保持路径顺序");
        check(Cell.choose(first, new Cell(o.north(4), null, Status.READY), eye, true) == first, "等距保留前格");
        for (var status : Status.values()) {
            if (status != Status.READY) {
                var skipped = new Cell(next.pos(), null, status);
                check(Cell.choose(null, skipped, eye, false) == null, "补建时跳过首格 " + status);
                check(Cell.choose(first, skipped, eye, true) == first, "跳过 " + status);
            }
        }
        var bend = List.of(o, o.east(2).north());
        var track = BuildRoute.trace(bend, true, 1).cells();
        check(BeltRoute.trace(bend, List.of(), true).cells().equals(track), "连续水平传送带");
        check(BeltRoute.output(track, 0) == Direction.EAST && BeltRoute.output(track, 1) == Direction.EAST
                && BeltRoute.output(track, 2) == Direction.NORTH && BeltRoute.output(track, 3) == Direction.NORTH,
                "传送带拐点朝下一格，末端延续上一段");
        var reverse = BuildRoute.trace(List.of(o, o.south().west()), false, 1).cells();
        check(BeltRoute.output(reverse, 0) == Direction.SOUTH && BeltRoute.output(reverse, 2) == Direction.WEST,
                "Z 优先反向绕角");
        check(!BeltRoute.trace(List.of(o, o.above()), List.of(), true).valid(), "拒绝原地升降");
        check(!BeltRoute.trace(List.of(o, o.west(), o), List.of(), true).valid(), "拒绝回折传送带");
        var hill = BeltRoute.trace(List.of(o, o.east(3).above(2)), List.of(), true);
        check(hill.valid() && hill.cells().equals(List.of(o, o.east(), o.east(2).above(), o.east(3).above(2)))
                && BeltRoute.slope(hill.cells(), 1) == Slope.UP && BeltRoute.slope(hill.cells(), 2) == Slope.UP
                && BeltRoute.slope(hill.cells(), 3) == Slope.FLAT, "连续上坡");
        var descent = BeltRoute.trace(List.of(o.east(3).above(2), o), List.of(), true);
        check(descent.valid() && descent.cells().equals(hill.cells().reversed())
                && BeltRoute.slope(descent.cells(), 1) == Slope.DOWN
                && BeltRoute.slope(descent.cells(), 2) == Slope.DOWN, "连续下坡");
        var rampCorner = BeltRoute.trace(List.of(o, o.east().north().above()), List.of(), true);
        check(rampCorner.valid() && rampCorner.cells().get(1).equals(o.east().above()), "拐角留平带");
        var tooSteep = BeltRoute.trace(List.of(o.west(3), o, o.east().above(2), o.east(3).above(2)),
                List.of(), true);
        check(!tooSteep.valid() && tooSteep.cells().get(3).equals(o)
                && tooSteep.issue().reason() == BeltLayout.Fault.RAMP
                && tooSteep.issue().index() == 3, "坡长不足锁在原落脚点");
        check(tooSteep.cells().reversed().get(tooSteep.issue(true).index()).equals(o), "反转后标记同一格");
        var crossed = BeltRoute.trace(List.of(o, o.east(), o.east().south(), o.south(), o, o.west()),
                List.of(), true);
        check(crossed.issue().index() == 4 && crossed.issue(true).index() == 1
                && crossed.issue().reason() == BeltLayout.Fault.DUPLICATE, "同层压线，圈出重叠点");
        check(!BeltRoute.trace(List.of(o.above(), o.east(), o.east(2).above()), List.of(), true).valid(), "谷底重叠");
        check(BeltRoute.trace(List.of(o, o.east(128)), List.of(), true).overflow(), "传送带上限");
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

    private static void risers() {
        var a = new BlockPos(7,-41,2);
        var b = a.east(4).above(3);
        var high = BuildRoute.conduit(List.of(a,b),List.of(),true).cells();
        check(high.equals(List.of(a,a.above(),a.above(2),a.above(3),b.west(3),b.west(2),b.west(),b)),
                "管线竖直上升，不能像传送带一样爬阶梯");
        check(BuildRoute.conduit(List.of(b,a),List.of(),true).cells().equals(high.reversed()),
                "反向绘制仍在高层平走");
        check(BuildRoute.conduit(List.of(a,b),List.of(false),true).cells().get(4).equals(a.east(4)),
                "锁定的低位走管不受下一段影响");
        var d = b.north(2);
        check(BuildRoute.conduit(List.of(a,d),List.of(),true).cells().subList(4,8)
                .equals(List.of(b.below(3),b.below(2),b.below(),b)), "斜跨先沿 X，在转角升层");
        check(BuildRoute.conduit(List.of(a,d),List.of(),false).cells().subList(2,6)
                .equals(List.of(a.north(2),a.north(2).above(),a.north(2).above(2),a.north(2).above(3))),
                "换边改走 Z，在另一角升层");
        var cap = BuildRoute.conduit(List.of(a,a.below(65).east(70)),List.of(),true);
        check(cap.overflow() && cap.cells().size() == BuildRoute.MAX_CELLS, "竖直段与平行段共享铺设上限");
    }

    private static void flyovers() {
        var home = new BlockPos(-6, 63, 14);
        for (var face : Direction.Plane.HORIZONTAL) {
            for (int n = 4; n <= 28; n++) {
                var end = home.relative(face, n);
                for (int a = 2; a <= n-2; a++) {
                    var at = home.relative(face, a);
                    var far = home.relative(face, Math.min(a+2, n-2));
                    var crossing = BeltArch.span(home, end, p -> p.equals(at) || p.equals(far)
                            ? BeltArch.Seat.CROSS : BeltArch.Seat.OPEN);
                    check(crossing != null && crossing.first().equals(at.above())
                            && crossing.last().equals(far.above()), "只抬横线与两股之间的过渡");
                    var route = BeltArch.trace(List.of(home, end, end), List.of(true), false,
                            java.util.Map.of(1, crossing));
                    check(route.valid() && route.cells().size() == n+1, "架桥不平移端点、不多收材料");
                    var forward = manifest(route.cells());
                    var reverse = manifest(route.cells().reversed());
                    for (int j = 0; j <= n; j++) {
                        var lower = home.relative(face, j);
                        var step = forward.get(j);
                        var back = reverse.get(n-j);
                        check(step.pos().equals(back.pos()) && step.exit() == face
                                && back.exit() == face.getOpposite(), "反向保持桥址");
                        var h = j >= a && j <= Math.min(a+2, n-2) ? 1 : 0;
                        check(step.pos().equals(lower.above(h)), "两条下穿线不被覆盖");
                        check((step.grade() == Slope.UP) == (back.grade() == Slope.DOWN)
                                && (step.grade() == Slope.DOWN) == (back.grade() == Slope.UP), "坡脚重算");
                    }
                    check(BeltArch.span(home, end, p -> p.equals(at) ? BeltArch.Seat.CROSS
                            : p.equals(at.relative(face)) ? BeltArch.Seat.FIXED : BeltArch.Seat.OPEN) == null,
                            "右肩不能借用旧带或碰到天花板");
                }
            }
            var end = home.relative(face, 6);
            check(BeltArch.span(home, end, p -> p.equals(home.relative(face))
                    ? BeltArch.Seat.CROSS : BeltArch.Seat.OPEN) == null, "入口必须留下平地");
            check(BeltArch.span(home, end.above(), p -> BeltArch.Seat.OPEN) == null, "不改手排坡道");
            var next = end.relative(face.getClockWise(), 5);
            var one = BeltArch.span(home, end, p -> p.distManhattan(home) == 3 ? BeltArch.Seat.CROSS : BeltArch.Seat.OPEN);
            var two = BeltArch.span(end, next, p -> p.distManhattan(next) == 2 ? BeltArch.Seat.CROSS : BeltArch.Seat.OPEN);
            var ext = BeltArch.trace(List.of(home,end,next), List.of(true,false), false, java.util.Map.of(1,one,2,two));
            check(ext.valid() && ext.cells().get(6).equals(end), "转折后可再架桥");
            manifest(ext.cells());
        }
    }

    private static void crossings() {
        var p = new BlockPos(15,-46,16);
        var faces = Direction.values();
        for (var enter : faces) for (var leave : faces) {
            var legs = List.of(p.relative(enter), p, p.relative(leave));
            var trail = PipeTrail.trace(legs, List.of(true, false), true);
            int both = (1 << enter.ordinal()) | (1 << leave.ordinal());
            check(trail.arms(p) == both, "incoming and outgoing retained");
            boolean through = enter.getAxis().isHorizontal() && enter.getAxis() == leave.getAxis();
            check((trail.check(p, 63, true, false) == PipeTrail.Conflict.NONE) == through, "saddle never turns");
            check(trail.check(p, both, false, false) == PipeTrail.Conflict.NONE, "open sleeve");
            for (int mask = 0; mask < 64; ++mask)
                check((trail.check(p, mask, false, false) == PipeTrail.Conflict.SHUT) == ((mask & both) != both),
                        "a capped arm cannot be treated as an installed link");
            check(trail.check(p, 63, false, true) == PipeTrail.Conflict.REMOVED, "no accidental tee on removal");
        }
        var path = List.of(p.west(2), p.east(2), p.east(2).north(2), p.north(2), p.south(2));
        var twice = PipeTrail.trace(path, List.of(), true);
        check(twice.arms(p) == 60 && twice.check(p, 60, true, false) == PipeTrail.Conflict.NONE,
                "two straight visits in perpendicular bores");
        check(twice.route().equals(BuildRoute.trace(path, true, 1))
                && twice.route().cells().size() == 12, "charge at most one item for a repeated site");
        check(twice.joins(p,0,60,false) && twice.joins(p,12,60,false) && !twice.joins(p,60,60,false)
                && !twice.joins(p,12,60,true) && !twice.joins(p,12,28,false), "crossings need an explicit junction");
        var corner = PipeTrail.trace(List.of(p.west(2),p,p.north(2),p,p.east(2),p,p.south(2)),List.of(),true);
        check(corner.arms(p)==60 && corner.check(p,60,true,false)==PipeTrail.Conflict.TURN,
                "an illegal turn is still illegal after revisiting all four sockets");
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

    private static void materialDirection() {
        var start = new BlockPos(-17, 7, 15);
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            if (x == 0 && z == 0) continue;
            for (int y = -3; y <= 3; y++) for (boolean xFirst : new boolean[]{false, true}) {
                var route = BeltRoute.trace(List.of(start, start.offset(x, y, z)), List.of(), xFirst);
                if (!route.valid()) continue;
                var forward = manifest(route.cells());
                var reverse = manifest(route.cells().reversed());
                for (int i = 0; i < forward.size(); i++) {
                    var one = forward.get(i);
                    var other = reverse.get(forward.size()-1-i);
                    check(one.pos().equals(other.pos()), "反转必须使用同一条世界路线");
                    check(switch (one.grade()) {
                        case FLAT -> other.grade() == Slope.FLAT;
                        case UP -> other.grade() == Slope.DOWN;
                        case DOWN -> other.grade() == Slope.UP;
                    }, "坡面保持，货流反向");
                    if (i != 0) check(forward.get(i-1).exit() == other.exit().getOpposite(), "逆行从原来入口运出");
                }
            }
        }
        var cross = List.of(start, start.east(2), start.east(2).south(3).above(2),
                start.west(1).south(3).above(2), start.west(1).north().above(2));
        var high = BeltRoute.trace(cross, List.of(), true);
        check(high.valid(), "高架穿越地面线");
        manifest(high.cells());
        manifest(high.cells().reversed());
        check(BeltLayout.LIMIT == BuildRoute.MAX_CELLS, "服务端和编辑器上限一致");
        check(BeltLayout.decode(start, new byte[129]).isEmpty(), "越长申请被拒");
        for (int bad : new int[]{12, 32, 64, 127, 255})
            check(BeltLayout.decode(start, new byte[]{(byte) bad}).isEmpty(), "未知坡度、无偿升级或越界标志");
        var east = new Step(start, Direction.EAST, Slope.FLAT, false, false);
        for (var wrong : List.of(new Step(start.east(), Direction.WEST, Slope.FLAT, false, false),
                new Step(start.east(2), Direction.EAST, Slope.FLAT, false, false),
                new Step(start.east(), Direction.NORTH, Slope.UP, false, false))) {
            check(BeltLayout.geometry(List.of(east, wrong)).index() == 1, "指定故障格，不更改其余方向");
        }
    }

    private static List<Step> manifest(List<BlockPos> cells) {
        var run = new ArrayList<Step>();
        for (int i = 0; i < cells.size(); i++) {
            run.add(new Step(cells.get(i), BeltRoute.output(cells, i), BeltRoute.slope(cells, i),
                    i % 2 == 0, i % 4 == 0));
        }
        var error = BeltLayout.geometry(run);
        check(error == BeltLayout.Issue.CLEAR, "客户端预览与服务端衔接检测一致：" + error);
        var received = BeltLayout.decode(run.getFirst().pos(), BeltLayout.encode(run));
        check(received.equals(run), "保留每格朝向、坡度、旧带与原带速");
        return received;
    }

    private static void pipeBudget() {
        var p = BlockPos.ZERO;
        var additions = new java.util.LinkedHashSet<BlockPos>();
        int limit = PipeReserve.LIMIT;
        for (int i = 0; i < limit; i++) additions.add(p.east(i));
        var empty = PipeReserve.measure(additions, (q, side) -> 0);
        check(empty.segments() == limit && empty.split() == null && !empty.partial(), "last legal glass segment");
        additions.add(p.east(limit));
        check(p.east(limit).equals(PipeReserve.measure(additions, (q, side) -> 0).split()), "first excess sleeve");

        // Two independent supply trunks with space for the spur but not a link.
        additions.clear();
        additions.add(p);
        additions.add(p.south());
        int half = limit / 2;
        var join = PipeReserve.measure(additions, (q, side) -> {
            if (q.getY() != 0) return 0;
            if (q.getZ() == 0 && q.getX() < 0 && q.getX() >= -half) return 63;
            if (q.getZ() == 1 && q.getX() > 0 && q.getX() <= half) return 63;
            return 0;
        });
        check(p.south().equals(join.split()), "one tee joins two districts");

        int east = 1 << Direction.EAST.ordinal(), west = 1 << Direction.WEST.ordinal();
        var crossing = p.east();
        var turn = p.east().south();
        var separate = PipeReserve.measure(java.util.Set.of(p), (q, side) -> {
            if (q.equals(crossing)) return side.getAxis() == Direction.Axis.X ? east | west : 12;
            if (q.equals(turn)) return 63;
            if (q.equals(p.east(2))) return east; // closed toward the crossing
            return q.equals(p.above()) ? -1 : 0;
        });
        check(separate.segments() == 2 && separate.partial(), "hidden continuation, isolated crossover, capped end");
        var loop = PipeReserve.measure(additions, (q, side) -> {
            if (q.equals(crossing)) return side.getAxis() == Direction.Axis.X ? east | west : 12;
            return q.equals(turn) ? 63 : 0;
        });
        check(loop.segments() == 5 && !loop.partial(), "both bores supplied by a single loop");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
