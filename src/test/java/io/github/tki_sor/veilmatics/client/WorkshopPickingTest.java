package io.github.tki_sor.veilmatics.client;

import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.joml.Matrix4f;

/** Numerically exercises the rendered projection and the world-space placement geometry. */
public final class WorkshopPickingTest {
    private WorkshopPickingTest() {}

    public static void main(String[] args) throws ReflectiveOperationException {
        // 距离焦点 10 格，相机高 8 格，水平退后 6 格。按南、西、北、东依次旋转。
        for (int width : new int[]{180, 320, 135}) {
            double half = 5.0 * width / 180;
            view(width, new Vec3(0, 8, -6), new Vec3(half, 0, 0), new Vec3(0, 3, 4));
            view(width, new Vec3(6, 8, 0), new Vec3(0, 0, half), new Vec3(-4, 3, 0));
            view(width, new Vec3(0, 8, 6), new Vec3(-half, 0, 0), new Vec3(0, 3, -4));
            view(width, new Vec3(-6, 8, 0), new Vec3(0, 0, -half), new Vec3(4, 3, 0));
        }

        checkEffectiveFov();
        checkPipeContact();
        checkLayerRay();
        checkLastCorner();
        var mob = new AABB(0, 0, 3, 1, 2, 4);
        Vec3 start = new Vec3(-0.3, 1, 0);
        check(WorkshopPicking.nearRay(mob, start, start.add(0, 0, 6)), "锁定生物附近允许小幅偏差");
        check(!WorkshopPicking.nearRay(mob, start, start.add(0, 0, 2)), "相机射线在墙前截止");
        check(!WorkshopPicking.nearRay(mob, start, start.add(-1, 0, 6)), "大幅移开不吸附");
        Vec3 ground = new Vec3(0, 0, 5);
        check(WorkshopPicking.assistSurface(mob, new BlockHitResult(ground, Direction.UP, BlockPos.ZERO, false)), "生物身后地面");
        check(!WorkshopPicking.assistSurface(mob, new BlockHitResult(ground, Direction.WEST, BlockPos.ZERO, false)), "侧面优先挖掘");
        check(!WorkshopPicking.assistSurface(mob, new BlockHitResult(ground.add(0, 1, 0), Direction.UP, BlockPos.ZERO, false)), "高于脚底的设备优先");
        Vec3 down = new Vec3(0, -1, 0);
        Vec3 point = WorkshopPicking.layerPoint(new Vec3(-0.01, 5, -2), down, -3);
        close(point, new Vec3(-0.01, -3, -2));
        check(WorkshopPicking.layerCell(point, -3).equals(new BlockPos(-1, -3, -2)), "负坐标向下取整");
        check(WorkshopPicking.layerCell(new Vec3(-1, Math.nextDown(-3.0), -2.01), -3)
                .equals(new BlockPos(-1, -3, -3)), "浮点误差不应改变锁定层");
        for (double y : new double[]{0, -1e-6, -1e-8, 1}) {
            check(WorkshopPicking.layerPoint(Vec3.ZERO, new Vec3(1, y, 0), -1) == null, "平行或向上");
        }
        check(WorkshopPicking.layerPoint(Vec3.ZERO, down, 1) == null, "背后");
        check(WorkshopPicking.layerPoint(Vec3.ZERO, down, 0) == null, "位于层面");

        Vec3 eye = new Vec3(8, 9, -2);
        check(WorkshopPicking.inReach(eye, new Vec3(11, 5, -2), 5.01), "范围内");
        check(!WorkshopPicking.inReach(eye, new Vec3(11, 5, -2), 5), "严格距离边界");
        check(!WorkshopPicking.inReach(eye, new Vec3(8, 9, 3.01), 5), "范围外");
        BlockPos support = new BlockPos(8, 6, -2);
        Vec3 face = new Vec3(8.5, 7, -1.5);
        var first = new BlockHitResult(face, Direction.UP, support, false);
        check(WorkshopPicking.unobstructed(first, support), "可见支撑面");
        check(WorkshopPicking.unobstructed(BlockHitResult.miss(face, Direction.UP, support.above()), support),
                "端点恰好在表面外");
        check(!WorkshopPicking.unobstructed(first, support.below()), "不可穿过支撑块");
        System.out.println("WorkshopPickingTest OK");
    }

    private static void checkPipeContact() {
        // 4 px tube body, positive and negative world coordinates, including a chunk corner.
        var anchors = new BlockPos[] {new BlockPos(-16, 95, 15), new BlockPos(16, -5, -16)};
        var arms = Shapes.rotateAll(Shapes.box(.375, .375, 0, .625, .625, .5));
        int missedBoxCentres = 0;
        for (var pipe : anchors) for (int mask = 0; mask < 64; mask++) {
            var shape = Shapes.box(.375, .375, .375, .625, .625, .625);
            for (var arm : Direction.values()) if ((mask & 1 << arm.ordinal()) != 0)
                shape = Shapes.or(shape, arms.get(arm));
            var bounds = shape.bounds().move(pipe);
            for (var face : Direction.values()) {
                var eye = Vec3.atCenterOf(pipe).relative(face, 2.0);
                var point = PlanPlacement.supportPoint(pipe, bounds, face, true);
                var hit = shape.clip(eye, point.relative(face, -1e-4), pipe);
                check(hit != null && !hit.isInside() && hit.getDirection() == face, "可接触管芯或管臂末端");
                close(hit.getLocation(), point);
                var old = PlanPlacement.supportPoint(pipe, bounds, face, false);
                if (shape.clip(eye, old.relative(face, -1e-4), pipe) == null) missedBoxCentres++;
                var cover = pipe.relative(face);
                var first = Shapes.block().clip(eye, point.relative(face, -1e-4), cover);
                check(first != null && !WorkshopPicking.unobstructed(first, pipe), "支架不可穿过遮挡");
            }
        }
        check(missedBoxCentres > 0, "验证必须能捕捉弯管外包盒中心落空");
    }

    private static void checkLastCorner() {
        var eye = new Vec3(0.486, 1.62, 1.497);
        var sibling = BlockPos.ZERO;
        var target = sibling.east();
        var first = Shapes.block().clip(eye, Vec3.atBottomCenterOf(target), sibling);
        check(first != null && first.getDirection() == Direction.SOUTH, "近格挡住远格支撑顶面中心");
        var corner = PlanPlacement.cornerPoint(target, first, Set.of(sibling));
        close(corner, new Vec3(1.875, 0, 0.875));
        var end = corner.add(corner.subtract(eye).scale(0.001));
        check(Shapes.block().clip(eye, end, sibling) == null, "补点仍须从近格外侧可见");
        var hit = Shapes.block().clip(eye, end, target.below());
        check(hit != null && hit.getDirection() == Direction.UP, "仍命中原支撑顶面");
        check(PlanPlacement.cornerPoint(target, first, Set.of()) == null, "已有障碍物不能当作本轮近格");
        check(PlanPlacement.cornerPoint(target.east(), first, Set.of(sibling)) == null, "不绕过非相邻方块");
        check(PlanPlacement.cornerPoint(sibling.south(), first, Set.of(sibling)) == null, "不绕过正对的面");
    }

    private static void checkLayerRay() {
        Vec3 ray = new Vec3(0, -Math.tan(Math.toRadians(55)), 1).normalize();
        Vec3 top = new Vec3(0.5, 1, 0.5);
        Vec3 origin = top.subtract(ray.scale(10));
        Vec3 bottom = WorkshopPicking.layerPoint(origin, ray, 0);
        BlockPos rear = new BlockPos(0, 0, 1);
        check(WorkshopPicking.layerCell(bottom, 0).equals(rear), "底面应落在后格");
        var first = WorkshopPicking.layerHit(origin, ray, 0, bottom, pos -> Shapes.block());
        check(first != null && first.getBlockPos().equals(BlockPos.ZERO)
                && first.getDirection() == Direction.UP && !first.isInside(), "先命中前格顶面");
        close(first.getLocation(), top);
        var dial = new BlockPos(0, -6, 3);
        var down = new Vec3(0, -2, 1).normalize();
        var read = WorkshopPicking.lowerFace(down, new Vec3(.5, 0, .8),
                p -> p.equals(dial) ? Shapes.block() : Shapes.empty());
        check(read != null && read.getBlockPos().equals(dial) && read.getDirection() == Direction.UP, "穿过空层命中分度板");
        var cover = new BlockPos(0, -4, 2);
        var roof = WorkshopPicking.lowerFace(down, new Vec3(.5, 0, .8),
                p -> p.equals(cover) || p.equals(dial) ? Shapes.block() : Shapes.empty());
        check(roof != null && roof.getBlockPos().equals(cover), "玻璃和屋顶都挡住探笔");
        var gap = WorkshopPicking.lowerFace(down, new Vec3(.5, 0, .8),
                p -> p.equals(cover) ? null : p.equals(dial) ? Shapes.block() : Shapes.empty());
        check(gap != null && gap.getType() == net.minecraft.world.phys.HitResult.Type.MISS, "未载入格不透视");
        check(WorkshopPicking.lowerFace(down, new Vec3(.5, 0, .8), p -> p.getY() < -10
                ? Shapes.block() : Shapes.empty()) == null, "测量深度有上限");
        var side = WorkshopPicking.layerHit(origin, ray, 0, bottom,
                pos -> pos.equals(rear) ? Shapes.block() : Shapes.empty());
        check(side != null && side.getBlockPos().equals(rear)
                && side.getDirection() == Direction.NORTH, "前格为空时应命中后格侧面");
        check(WorkshopPicking.layerHit(origin, ray, 0, bottom,
                pos -> pos.getY() == 0 ? Shapes.empty() : Shapes.block()) == null, "忽略上下邻层");
    }

    private static void view(int width, Vec3 origin, Vec3 left, Vec3 up) throws ReflectiveOperationException {
        // NearPlane 的构造器是私有的。只替代依赖渲染窗口的相机构造，保留游戏投影实现。
        var constructor = Camera.NearPlane.class.getDeclaredConstructor(Vec3.class, Vec3.class, Vec3.class);
        constructor.setAccessible(true);
        var plane = constructor.newInstance(origin.scale(-1), left, up);
        double center = width / 2.0;
        var inverse = inverseView(width, origin, 2 * Math.atan(0.5));
        projected(plane, inverse, origin, width, center, 90, Vec3.ZERO);
        projected(plane, inverse, origin, width, 0, 90, left);
        projected(plane, inverse, origin, width, width, 90, left.scale(-1));
        // 上下边缘分别下降 5 和 11 格才到裁剪面，按相似三角形外推到地面。
        Vec3 horizontal = new Vec3(up.x, 0, up.z);
        projected(plane, inverse, origin, width, center, 0, horizontal.scale(2.5));
        projected(plane, inverse, origin, width, center, 180, horizontal.scale(-12.5 / 11));
    }

    private static void checkEffectiveFov() {
        Vec3 origin = new Vec3(0, 8, -6);
        var standard = inverseView(320, origin, Math.toRadians(40));
        var narrow = inverseView(320, origin, Math.toRadians(10));
        var center = WorkshopPicking.cursorRay(narrow, 160, 90, 320, 180);
        check(center.distanceTo(WorkshopPicking.cursorRay(standard, 160, 90, 320, 180)) < 1e-6,
                "FOV changes scale, not the middle of the screen");
        double standardOffset = edgeX(standard, origin);
        double narrowOffset = edgeX(narrow, origin);
        check(Math.abs(standardOffset - 10 * Math.tan(Math.toRadians(20)) * 320 / 180) < 1e-4,
                "actual 40-degree projection offset");
        check(Math.abs(narrowOffset - 10 * Math.tan(Math.toRadians(5)) * 320 / 180) < 1e-4,
                "actual 10-degree projection offset");
        check(WorkshopPicking.cursorRay(narrow, 10, 10, 0, 180) == Vec3.ZERO, "empty viewport");
    }

    private static double edgeX(Matrix4f inverse, Vec3 origin) {
        var edge = WorkshopPicking.cursorRay(inverse, 0, 90, 320, 180);
        return WorkshopPicking.layerPoint(origin, edge, 0).x;
    }

    private static Matrix4f inverseView(int width, Vec3 origin, double fov) {
        var rotation = new Matrix4f().lookAlong((float)-origin.x, (float)-origin.y, (float)-origin.z, 0, 1, 0);
        return new Matrix4f().perspective((float)fov, width / 180.0F, 0.05F, 512, true).mul(rotation).invert();
    }

    private static void projected(Camera.NearPlane plane, Matrix4f inverse, Vec3 origin, int width,
                                  double x, double y, Vec3 expected) {
        Vec3 ray = WorkshopPicking.cursorRay(inverse, x, y, width, 180);
        check(Math.abs(ray.length() - 1) < 1e-9, "射线必须归一化");
        var old = plane.getPointOnPlane((float)(2*x/width - 1), (float)(1 - 2*y/180)).normalize();
        check(ray.distanceTo(old) < 1e-6, "unchanged no-mod camera direction");
        check(WorkshopPicking.layerPoint(origin, ray, 0).distanceTo(expected) < 1e-5, "expected floor point " + expected);
    }

    private static void close(Vec3 actual, Vec3 expected) {
        check(actual != null && actual.distanceTo(expected) < 1e-8, "期望 " + expected + " 实得 " + actual);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
