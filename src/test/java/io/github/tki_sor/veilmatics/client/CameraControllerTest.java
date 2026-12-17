package io.github.tki_sor.veilmatics.client;

import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/** 使用原版数学函数验证镜头与输入坐标，无需图形窗口。 */
public final class CameraControllerTest {
    private CameraControllerTest() {}

    public static void main(String[] args) {
        CameraRailTest.check();
        cutMesh();
        CameraController.reset();
        check(!CameraController.controlsActive(), "没有客户端时不应处理输入");
        check(!CameraController.projectionReady(), "进入前未完成投影");
        for (int turn = 0; turn < 4; turn++) {
            check(CameraController.yaw() == turn * 90, "拖动后到达预期朝向");
            for (int facing : new int[]{-180, -137, -90, -36, 0, 38, 90, 162, 180}) {
                for (int x = -1; x <= 1; x++) {
                    for (int z = -1; z <= 1; z++) {
                        movement(turn, facing, new Vec2(x, z).normalized());
                    }
                }
            }
            CameraController.projectionUpdated();
            check(CameraController.projectionReady(), "新帧刷新投影");
            CameraController.rotateBy(90, 0);
            check(!CameraController.projectionReady(), "旋转后等待新投影");
        }
        check(CameraController.yaw() == 0, "整圈归零");
        WorkshopGaitTest.run();
        orbitAngles();
        planning();
        siteView();
        zoom();
        modes();
        System.out.println("CameraControllerTest OK");
    }

    private static void modes() {
        WorkshopMode.startBuilding();
        check(!WorkshopMode.combat() && CameraController.yaw() == 180 && CameraController.distance() == 19,
                "试玩朝北，建造视角覆盖厂区");
        CameraController.reset();
        check(CameraController.yaw() == 0 && CameraController.distance() == 15, "正常世界保留默认视角");
        for (var type : HitResult.Type.values()) {
            check(WorkshopMode.allowsAttack(false, type, false) == (type == HitResult.Type.BLOCK),
                    "建造只能拆除方块");
            check(!WorkshopMode.allowsAttack(false, type, true), "建造不触发穿刺");
            for (boolean piercing : new boolean[]{false, true}) {
                check(WorkshopMode.allowsAttack(true, type, piercing) == (type != HitResult.Type.BLOCK),
                        "攻击不拆除方块");
            }
        }
    }

    private static void movement(int turn, int facing, Vec2 keys) {
        var input = CameraController.screenMovement(keys, facing);
        // Entity.getInputVector 将相对角色的左右、前后分量变换到世界空间。
        float angle = facing * (float) (Math.PI / 180.0);
        float dx = input.x * Mth.cos(angle) - input.y * Mth.sin(angle);
        float dz = input.x * Mth.sin(angle) + input.y * Mth.cos(angle);
        Vec2 expected = switch (turn) {
            case 0 -> keys;
            case 1 -> new Vec2(-keys.y, keys.x);
            case 2 -> keys.negated();
            default -> new Vec2(keys.y, -keys.x);
        };
        check(new Vec2(dx, dz).distanceToSqr(expected) < 1.0e-8F,
                "移动方向错误，镜头 " + turn + " 人物 " + facing + " 输入 " + keys);
    }

    private static void orbitAngles() {
        CameraController.rotateBy(22.5, -10);
        check(CameraController.yaw() == 22.5F && CameraController.pitch() == 45, "拖动同时改变航向和俯角");
        CameraController.rotateBy(-45, -100);
        check(CameraController.yaw() == 337.5F && CameraController.pitch() == 25, "越过零度和俯角下界");
        CameraController.rotateBy(45, 100);
        check(CameraController.yaw() == 22.5F && CameraController.pitch() == 80, "俯角上界");
        CameraController.reset();
    }

    private static void cutMesh() {
        for (int start : new int[]{-65, -17, -1, 63, 76, 303}) {
            // A 16³ section plus two neighbours at every face for ambient occlusion.
            var source = new BoundingBox(-2, start - 2, -2, 17, start + 17, 17);
            for (int top = start - 4; top <= start + 18; top++) {
                var view = WorkshopCutaway.visibleVolume(source, top);
                for (int y = start - 3; y <= start + 18; y++) {
                    for (int x : new int[]{-3, -2, 0, 15, 17, 18}) {
                        boolean keep = y <= top && source.isInside(x, y, x);
                        check(keep == view.isInside(x, y, x), "施工层边缘或相邻区段误剔除");
                    }
                }
                check(source.maxY() == start + 17 && source.minY() == start - 2, "光照与下一任务必须保留原切片");
            }
            check(source == WorkshopCutaway.visibleVolume(source, Integer.MAX_VALUE), "跟随模式不创建额外切片");
            check(WorkshopCutaway.blockTop(Integer.MAX_VALUE) == 2147483648.0,
                    "跟随模式的无裁剪高度不能向下溢出");
            check(WorkshopCutaway.blockTop(-57) == -56.0, "负高度保留最后一格的顶面");
        }
    }

    private static void planning() {
        var level = LevelHeightAccessor.create(-64, 384);
        var start = new Vec3(5, -0.2, -3);
        CameraController.rotateBy(-90, 0);
        CameraController.zoom(Math.log(1.5) / Math.log(1.10), 0);
        CameraController.updateDistance(1_000_000_000L);
        CameraController.projectionUpdated();
        CameraController.togglePlan(start, level);
        check(!CameraController.projectionReady(), "规划模式等待新投影");
        check(CameraController.layer() == -1, "负高度向下取整");
        CameraController.pan(Vec2.UNIT_Y);
        check(CameraController.focus(0).distanceToSqr(new Vec3(5, -1, -3)) < 1e-10, "平移起点");
        check(CameraController.focus(0.5F).distanceToSqr(new Vec3(5.125, -1, -3)) < 1e-10, "平移插值");
        CameraController.stopPan();
        check(CameraController.focus(0).equals(CameraController.focus(1)), "打开菜单后焦点保持静止");
        CameraController.projectionUpdated();
        CameraController.scrollLayer(1, level);
        check(!CameraController.projectionReady(), "调层等待新投影");
        check(CameraController.focus(0).y == 0 && CameraController.focus(1).y == 0, "调层无滞后");
        CameraController.scrollLayer(Integer.MAX_VALUE, level);
        check(CameraController.layer() == level.getMaxY(), "施工层上限");
        CameraController.scrollLayer(Integer.MIN_VALUE, level);
        check(CameraController.layer() == level.getMinY(), "施工层下限");
        CameraController.togglePlan(start, level);
        check(CameraController.distance() == 10 && CameraController.yaw() == 270, "切换跟随时保留视角");
        CameraController.zoom(-100, 1_000_000_000L);
        CameraController.updateDistance(2_000_000_000L);
        check(CameraController.distance() == 32, "最远距离");
        CameraController.projectionUpdated();
        CameraController.toggle();
        check(!CameraController.projectionReady(), "切回原版等待新投影");
        CameraController.toggle();
        check(CameraController.distance() == 32 && CameraController.yaw() == 270, "切回作坊时保留视角");
        CameraController.reset();
        check(CameraController.distance() == 15 && CameraController.yaw() == 0, "退出世界后复位");
    }

    private static void siteView() {
        var level = LevelHeightAccessor.create(-64, 384);
        var start = new Vec3(17.125, 74, -6.25);
        for (int chunks = 1; chunks <= 32; chunks++)
            check(CameraController.planLimit(chunks) == Math.clamp(12 * chunks, 32, 72), "加载半径约束总览");
        for (int leave = 0; leave < 3; leave++) {
            CameraController.reset();
            CameraController.rotateBy(207.25, 3.75);
            CameraController.zoom(-1.5, 0);
            float close = CameraController.updateDistance(500_000_000L);
            CameraController.togglePlan(start, level);
            CameraController.zoom(-200, 1_000_000_000L);
            check(CameraController.updateDistance(2_000_000_000L) == 72 && CameraController.wholeSite(), "全厂进入画面");
            check(CameraController.focus(1).equals(start), "总览不移动施工原点");
            check(WorkshopPicking.layerPoint(start.add(0, 72, 0), new Vec3(0,-1,0), 74).equals(start), "远景仍命中原施工平面");
            check(!WorkshopPicking.inReach(start.add(0, 72, 0), start, 5.5), "抬高相机不延长触及范围");
            if (leave == 0) CameraController.togglePlan(start, level);
            if (leave == 1) CameraController.recenter();
            if (leave == 2) { CameraController.toggle(); CameraController.toggle(); }
            check(!CameraController.wholeSite() && CameraController.distance() == close
                    && CameraController.yaw() == 207.25 && CameraController.pitch() == 58.75, "回到原来机位");
        }
        CameraController.togglePlan(start, level);
        CameraController.zoom(-999, 0);
        CameraController.togglePlan(start, level);
        check(CameraController.updateDistance(1_000_000_000) < 32, "未画出的全景不会在跟随时迟到");
        CameraController.togglePlan(start, level);
        CameraController.zoom(-999, 0);
        CameraController.updateDistance(1_000_000_000);
        CameraController.zoom(11, 2_000_000_000L);
        CameraController.togglePlan(start, level);
        check(CameraController.distance() < 32 && CameraController.distance() > 24, "滚回近景后保留新距离");
        CameraController.reset();
    }

    private static void zoom() {
        CameraController.reset();
        // A quarter-detent takes effect before a whole notch accumulates, without a position jump.
        CameraController.zoom(0.25, 0);
        check(CameraController.distance() == 15, "输入不会跳过正在显示的画面");
        float fraction = CameraController.updateDistance(16_000_000L);
        check(fraction < 15 && fraction > 15 * Math.pow(1.10, -0.25), "不足一格滚轮也有连续缩放");
        CameraController.zoom(-0.25, 16_000_000L);
        check(CameraController.updateDistance(32_000_000L) > fraction, "快速反向应马上转向");
        check(CameraController.updateDistance(1_000_000_000L) == 15, "反向同样位移抵消目标");
        CameraController.zoom(200, 1_000_000_000L);
        check(CameraController.updateDistance(2_000_000_000L) == 6, "最近距离");
        CameraController.zoom(200, 2_000_000_000L);
        CameraController.zoom(-1, 2_000_000_001L);
        check(CameraController.updateDistance(3_000_000_000L) == 6.6F, "边界过量不得积压");
        CameraController.zoom(-200, 3_000_000_000L);
        check(CameraController.updateDistance(4_000_000_000L) == 32, "最远距离");

        CameraController.reset();
        CameraController.zoom(2, 0);
        float visibleBeforeReverse = CameraController.updateDistance(16_000_000L);
        CameraController.zoom(-2, 90_000_000L);
        check(CameraController.distance() == visibleBeforeReverse, "未渲染的旧轨迹不能改写画面");
        check(CameraController.updateDistance(100_000_000L) > visibleBeforeReverse,
                "卡顿后首个可见帧也必须按反向后的目标移动");

        float lowFps = zoomAt125ms(4);
        float highFps = zoomAt125ms(15);
        check(lowFps == highFps, "同一墙钟时间的缩放与渲染帧率无关");
        CameraController.reset();
    }

    private static float zoomAt125ms(int frames) {
        CameraController.reset();
        CameraController.zoom(3, 0);
        for (int i = 1; i <= frames; i++) CameraController.updateDistance(i * 125_000_000L / frames);
        return CameraController.distance();
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
