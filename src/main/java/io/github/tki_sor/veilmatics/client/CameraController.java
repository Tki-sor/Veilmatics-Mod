package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/** 客户端视角状态。规划移动只改变焦点，不修改玩家位置或交互距离。 */
public final class CameraController {
    private static final float DEFAULT_DISTANCE = 15.0F;
    private static final float DEFAULT_PITCH = 55.0F;
    private static final double ORBIT_SENSITIVITY = 0.25;
    private static final float MIN_DISTANCE = 6.0F;
    private static final float MAX_DISTANCE = 32.0F;
    private static final double ZOOM_PER_STEP = Math.log(1.10);
    private static final double ZOOM_RATE_PER_NANOSECOND = 18.0e-9;
    private static final double ZOOM_SETTLED = 0.002;
    private static boolean enabled = true;
    private static boolean planning;
    private static boolean projectionReady;
    private static float yaw;
    private static float pitch = DEFAULT_PITCH;
    private static boolean orbiting;
    private static double distance = DEFAULT_DISTANCE;
    private static double zoomTarget = DEFAULT_DISTANCE;
    private static long zoomSampledAt;
    private static int lockedLayer;
    private static Vec3 previous = Vec3.ZERO;
    private static Vec3 center = Vec3.ZERO;
    private static boolean pointerOwned;
    private static boolean dragging;
    private static double dragX, dragY;

    private CameraController() {}

    private static boolean playerCamera(Minecraft mc) {
        return mc != null && mc.level != null && mc.player != null && mc.player.isAlive()
                && !mc.player.isSleeping() && mc.getCameraEntity() == mc.player;
    }

    static boolean inGame() {
        var mc = Minecraft.getInstance();
        return playerCamera(mc) && mc.gui.screen() == null && mc.gui.overlay() == null
                && mc.isWindowActive() && (enabled || mc.mouseHandler.isMouseGrabbed());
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

    /// Suppress steering while a transition is converging on the player's
    /// own bearing. This prevents a screen-relative turn feeding back into it.
    public static boolean walkFacing() {
        return controlsActive() && !planning();
    }

    public static float yaw() {
        return yaw;
    }

    public static float pitch() {
        return pitch;
    }

    public static float fov() {
        return 40.0F;
    }

    public static float distance() {
        return (float) distance;
    }

    public static void zoom(double steps) {
        zoom(steps, System.nanoTime());
    }

    static void zoom(double steps, long now) {
        if (!Double.isFinite(steps) || steps == 0) return;
        double next = Math.clamp(zoomTarget * Math.exp(-steps * ZOOM_PER_STEP), MIN_DISTANCE, MAX_DISTANCE);
        if (next == zoomTarget) return;
        // Retarget the distance actually displayed, not an unrendered extrapolation of the old goal.
        // While moving, coalesce inputs until the next frame without resetting its elapsed time.
        if (distance == zoomTarget) zoomSampledAt = now;
        zoomTarget = next;
    }

    public static float updateDistance() {
        return updateDistance(System.nanoTime());
    }

    static float updateDistance(long now) {
        if (distance != zoomTarget) {
            double remaining = (distance - zoomTarget)
                    * Math.exp(-Math.max(0L, now - zoomSampledAt) * ZOOM_RATE_PER_NANOSECOND);
            distance = Math.abs(remaining) <= ZOOM_SETTLED ? zoomTarget : zoomTarget + remaining;
        }
        zoomSampledAt = now;
        return (float) distance;
    }

    private static void setDistance(float value) {
        distance = zoomTarget = value;
    }

    public static Vec3 focus(float partialTicks) {
        if (planning) return previous.lerp(center, partialTicks);
        var mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return Vec3.ZERO;
        return mc.player.getPosition(partialTicks).add(0, mc.player.getBbHeight() * 0.5, 0);
    }

    static void toggle() {
        WorkshopMode.interrupt(Minecraft.getInstance());
        WorkshopMode.reset();
        enabled = !enabled;
        syncMouse();
        recenter();
    }

    static void recenter() {
        stopOrbit();
        projectionReady = false;
        dragging = false;
        planning = false;
        previous = center = Vec3.ZERO;
        lockedLayer = 0;
    }

    static void togglePlan(Vec3 position, LevelHeightAccessor level) {
        projectionReady = false;
        dragging = false;
        WorkshopMode.interrupt(Minecraft.getInstance());
        WorkshopMode.reset();
        planning = !planning;
        if (planning) {
            lockedLayer = Math.clamp(Mth.floor(position.y), level.getMinY(), level.getMaxY());
            previous = center = new Vec3(position.x, lockedLayer, position.z);
        }
    }

    static void rotateBy(double horizontal, double vertical) {
        if (!Double.isFinite(horizontal) || !Double.isFinite(vertical)) return;
        float nextYaw = (float) Mth.positiveModulo(yaw + horizontal, 360.0);
        if (nextYaw == 360.0F) nextYaw = 0.0F;
        float nextPitch = (float) Math.clamp(pitch + vertical, 25.0, 80.0);
        if (nextYaw == yaw && nextPitch == pitch) return;
        yaw = nextYaw;
        pitch = nextPitch;
        projectionReady = false;
    }

    public static boolean orbiting() { return orbiting; }

    public static void startOrbit() {
        if (!worldPointer()) return;
        var mc = Minecraft.getInstance();
        WorkshopDock.stopPinning();
        WorkshopMode.releaseWorldInput(mc);
        orbiting = true;
        mc.mouseHandler.grabMouse();
    }

    public static void orbit(double dx, double dy) {
        if (orbiting && controlsActive()) rotateBy(dx * ORBIT_SENSITIVITY, dy * ORBIT_SENSITIVITY);
    }

    public static void mouseReleased() { orbiting = false; }

    public static void stopOrbit() {
        if (!orbiting) return;
        Minecraft.getInstance().mouseHandler.releaseMouse();
        mouseReleased();
    }

    public static void scrollLayer(int steps, LevelHeightAccessor level) {
        if (!planning || steps == 0) return;
        projectionReady = false;
        lockedLayer = Math.clamp((long) lockedLayer + steps, level.getMinY(), level.getMaxY());
        previous = new Vec3(previous.x, lockedLayer, previous.z);
        center = new Vec3(center.x, lockedLayer, center.z);
    }

    /** 屏幕左、前两个分量先转为世界坐标，再转为目标朝向的局部坐标。 */
    public static Vec2 screenMovement(Vec2 input, float targetYaw) {
        return input.rotate(Math.toRadians(yaw() - targetYaw));
    }

    static void stopPan() {
        previous = center;
    }

    static void pan(Vec2 input) {
        var movement = screenMovement(input.normalized(), 0).scale(distance() / 40.0F);
        previous = center;
        center = center.add(movement.x, 0, movement.y);
    }

    public static void setDragging(boolean pressed) {
        dragging = pressed;
        if (pressed) {
            dragX = cursorX();
            dragY = cursorY();
        }
    }

    public static void drag() {
        if (!dragging) return;
        if (!planning() || !worldPointer()) {
            dragging = false;
            return;
        }
        var mc = Minecraft.getInstance();
        var camera = mc.gameRenderer.mainCamera();
        var window = mc.getWindow();
        int w = window.getGuiScaledWidth(), h = window.getGuiScaledHeight();
        double x = cursorX(), y = cursorY();
        if (projectionReady && camera.isInitialized()) {
            var inverse = WorkshopPicking.inverseProjection(camera);
            var origin = camera.position();
            var from = WorkshopPicking.layerPoint(origin, WorkshopPicking.cursorRay(inverse, dragX, dragY, w, h), lockedLayer);
            var to = WorkshopPicking.layerPoint(origin, WorkshopPicking.cursorRay(inverse, x, y, w, h), lockedLayer);
            if (from != null && to != null) {
                // 拖动前后的地面交点之差同时修正透视、旋转和缩放。
                var offset = from.subtract(to);
                previous = previous.add(offset.x, 0, offset.z);
                center = center.add(offset.x, 0, offset.z);
            }
        }
        dragX = x;
        dragY = y;
    }

    // 仅在模式改变时切换 SDL 相对模式。菜单自行管理指针位置与按键状态。
    static void syncMouse() {
        var mc = Minecraft.getInstance();
        if (!controlsActive()) {
            dragging = false;
            stopOrbit();
        }
        if (mc == null || mc.level == null || mc.player == null || !mc.isWindowActive()
                || mc.gui.screen() != null || mc.gui.overlay() != null) return;
        var mouse = mc.mouseHandler;
        if (active()) {
            if (!orbiting) {
                if (mouse.isMouseGrabbed()) mouse.releaseMouse();
                mouse.onInputTypeChanged(InputType.MOUSE);
            }
            pointerOwned = true;
        } else if (pointerOwned) {
            pointerOwned = false;
            mouse.grabMouse();
        }
    }

    public static double cursorX() {
        var mc = Minecraft.getInstance();
        return mc.mouseHandler.getScaledXPos(mc.getWindow());
    }

    public static double cursorY() {
        var mc = Minecraft.getInstance();
        return mc.mouseHandler.getScaledYPos(mc.getWindow());
    }

    public static boolean worldPointer() {
        if (orbiting || !controlsActive()) return false;
        var window = Minecraft.getInstance().getWindow();
        double x = cursorX(), y = cursorY();
        return x >= 0 && y >= 0 && x < window.getGuiScaledWidth() && y < window.getGuiScaledHeight()
                && !WorkshopDock.contains(x, y);
    }

    static void startDemo() {
        reset();
        yaw = 180.0F;
        setDistance(19.0F);
    }

    static void reset() {
        WorkshopMode.reset();
        pointerOwned = false;
        enabled = true;
        yaw = 0.0F;
        pitch = DEFAULT_PITCH;
        setDistance(DEFAULT_DISTANCE);
        recenter();
    }
}
