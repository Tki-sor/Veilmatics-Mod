package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/** 客户端视角状态。规划移动只改变焦点，不修改玩家位置或交互距离。 */
public final class CameraController {
    private static final float DEFAULT_DISTANCE = 15.0F;
    private static boolean enabled = true;
    private static boolean planning;
    private static boolean projectionReady;
    private static int quarterTurns;
    private static float distance = DEFAULT_DISTANCE;
    private static int lockedLayer;
    private static Vec3 previous = Vec3.ZERO;
    private static Vec3 center = Vec3.ZERO;
    private static double cursorU = 0.5;
    private static double cursorV = 0.5;

    private CameraController() {}

    private static boolean playerCamera(Minecraft mc) {
        return mc != null && mc.level != null && mc.player != null && mc.player.isAlive()
                && !mc.player.isSleeping() && mc.getCameraEntity() == mc.player;
    }

    static boolean inGame() {
        var mc = Minecraft.getInstance();
        return playerCamera(mc) && mc.gui.screen() == null && mc.gui.overlay() == null
                && mc.isWindowActive() && mc.mouseHandler.isMouseGrabbed();
    }

    /** 背包和菜单保留视角，但将所有输入交还原版。 */
    public static boolean active() {
        return enabled && playerCamera(Minecraft.getInstance());
    }

    public static boolean controlsActive() {
        return enabled && inGame();
    }

    public static void projectionUpdated() {
        projectionReady = true;
    }

    static boolean projectionReady() {
        return projectionReady;
    }

    public static boolean planning() {
        return planning && active();
    }

    public static int layer() {
        if (planning) return lockedLayer;
        var mc = Minecraft.getInstance();
        return mc == null || mc.player == null ? 0 : mc.player.getBlockY();
    }

    public static float yaw() {
        return quarterTurns * 90.0F;
    }

    public static float pitch() {
        return 55.0F;
    }

    public static float fov() {
        return 40.0F;
    }

    public static float distance() {
        return distance;
    }

    public static Vec3 focus(float partialTicks) {
        if (planning) return previous.lerp(center, partialTicks);
        var mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return Vec3.ZERO;
        return mc.player.getPosition(partialTicks).add(0, mc.player.getBbHeight() * 0.5, 0);
    }

    static void toggle() {
        enabled = !enabled;
        recenter();
    }

    static void recenter() {
        projectionReady = false;
        planning = false;
        previous = center = Vec3.ZERO;
        lockedLayer = 0;
        cursorU = cursorV = 0.5;
    }

    static void togglePlan(Vec3 position, LevelHeightAccessor level) {
        projectionReady = false;
        planning = !planning;
        if (planning) {
            lockedLayer = Math.clamp(Mth.floor(position.y), level.getMinY(), level.getMaxY());
            previous = center = new Vec3(position.x, lockedLayer, position.z);
        }
    }

    static void rotate(int turns) {
        projectionReady = false;
        quarterTurns = Math.floorMod(quarterTurns + turns, 4);
    }

    static void scroll(int steps, boolean shift, LevelHeightAccessor level) {
        projectionReady = false;
        if (planning && shift) {
            lockedLayer = Math.clamp((long) lockedLayer + steps, level.getMinY(), level.getMaxY());
            previous = new Vec3(previous.x, lockedLayer, previous.z);
            center = new Vec3(center.x, lockedLayer, center.z);
        } else {
            distance = Math.clamp(distance - steps, 6.0F, 32.0F);
        }
    }

    /** 屏幕左、前两个分量先转为世界坐标，再转为目标朝向的局部坐标。 */
    public static Vec2 screenMovement(Vec2 input, float targetYaw) {
        return input.rotate(Math.toRadians(yaw() - targetYaw));
    }

    static void stopPan() {
        previous = center;
    }

    static void pan(Vec2 input) {
        var movement = screenMovement(input.normalized(), 0).scale(distance / 40.0F);
        previous = center;
        center = center.add(movement.x, 0, movement.y);
    }

    /** 使用归一化坐标保存光标，切换窗口大小或 GUI 缩放时保持相对位置。 */
    public static void moveCursor(double dx, double dy) {
        var window = Minecraft.getInstance().getWindow();
        cursorU = Math.clamp(cursorU + dx / Math.max(1, window.getScreenWidth()), 0.0, 1.0);
        cursorV = Math.clamp(cursorV + dy / Math.max(1, window.getScreenHeight()), 0.0, 1.0);
    }

    public static double cursorX() {
        int width = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        return Math.min(width - 1, cursorU * width);
    }

    public static double cursorY() {
        int height = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        return Math.min(height - 1, cursorV * height);
    }

    static void reset() {
        enabled = true;
        quarterTurns = 0;
        distance = DEFAULT_DISTANCE;
        recenter();
    }
}
