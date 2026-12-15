package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.HitResult;

/** 作坊内的交互模式。规划始终属于建造，攻击只在跟随视角生效。 */
public final class WorkshopMode {
    private static boolean combat;

    private WorkshopMode() {}

    public static boolean combat() { return combat; }

    public static void toggle(Minecraft mc) {
        if (!CameraController.controlsActive()) return;
        interrupt(mc);
        combat = !combat;
        CameraController.recenter();
    }

    public static void startBuilding() {
        CameraController.startDemo();
    }

    static void reset() { combat = false; }

    static void interrupt(Minecraft mc) {
        if (mc == null || mc.player == null) return;
        WorkshopDock.stopPinning();
        WorkshopPlan.pause();
        CameraController.setDragging(false);
        CameraController.stopOrbit();
        releaseWorldInput(mc);
    }

    static void releaseWorldInput(Minecraft mc) {
        release(mc.options.keyAttack);
        release(mc.options.keyUse);
        if (mc.gameMode != null) mc.gameMode.stopDestroyBlock();
    }

    private static void release(KeyMapping mapping) {
        mapping.setDown(false);
        while (mapping.consumeClick()) {
            // 模式改变前排队的点击不能在新模式下重放。
        }
    }

    public static boolean allowsAttack(boolean combat, HitResult.Type target, boolean piercing) {
        return combat ? target != HitResult.Type.BLOCK
                : target == HitResult.Type.BLOCK && !piercing;
    }
}
