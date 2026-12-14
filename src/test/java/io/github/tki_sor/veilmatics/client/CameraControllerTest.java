package io.github.tki_sor.veilmatics.client;

import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/** 使用原版数学函数验证镜头与输入坐标，无需图形窗口。 */
public final class CameraControllerTest {
    private CameraControllerTest() {}

    public static void main(String[] args) {
        CameraController.reset();
        check(!CameraController.controlsActive(), "没有客户端时不应处理输入");
        check(!CameraController.projectionReady(), "进入前未完成投影");
        for (int turn = 0; turn < 4; turn++) {
            check(CameraController.yaw() == turn * 90, "每步旋转 90 度");
            for (int facing : new int[]{-180, -137, -90, -36, 0, 38, 90, 162, 180}) {
                for (int x = -1; x <= 1; x++) {
                    for (int z = -1; z <= 1; z++) {
                        movement(turn, facing, new Vec2(x, z).normalized());
                    }
                }
            }
            CameraController.projectionUpdated();
            check(CameraController.projectionReady(), "新帧刷新投影");
            CameraController.rotate(1);
            check(!CameraController.projectionReady(), "旋转后等待新投影");
        }
        check(CameraController.yaw() == 0, "整圈归零");
        planning();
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

    private static void planning() {
        var level = LevelHeightAccessor.create(-64, 384);
        var start = new Vec3(5, -0.2, -3);
        CameraController.rotate(-1);
        CameraController.scroll(5, false, level);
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
        CameraController.scroll(1, true, level);
        check(!CameraController.projectionReady(), "调层等待新投影");
        check(CameraController.focus(0).y == 0 && CameraController.focus(1).y == 0, "调层无滞后");
        CameraController.scroll(Integer.MAX_VALUE, true, level);
        check(CameraController.layer() == level.getMaxY(), "施工层上限");
        CameraController.scroll(Integer.MIN_VALUE, true, level);
        check(CameraController.layer() == level.getMinY(), "施工层下限");
        CameraController.togglePlan(start, level);
        check(CameraController.distance() == 10 && CameraController.yaw() == 270, "切换跟随时保留视角");
        CameraController.scroll(100, false, level);
        check(CameraController.distance() == 6, "最近距离");
        CameraController.scroll(-100, false, level);
        check(CameraController.distance() == 32, "最远距离");
        CameraController.projectionUpdated();
        CameraController.toggle();
        check(!CameraController.projectionReady(), "切回原版等待新投影");
        CameraController.toggle();
        check(CameraController.distance() == 32 && CameraController.yaw() == 270, "切回作坊时保留视角");
        CameraController.reset();
        check(CameraController.distance() == 15 && CameraController.yaw() == 0, "退出世界后复位");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
