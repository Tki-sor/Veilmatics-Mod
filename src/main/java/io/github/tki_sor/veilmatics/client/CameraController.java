package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.Camera;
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
    private static final float SITE_DISTANCE = 72.0F;
    private static float returnDistance = DEFAULT_DISTANCE;
    private static final double ZOOM_PER_STEP = Math.log(1.10);
    private static final CameraRail rail = new CameraRail();
    private static float visibleYaw, visiblePitch;
    private static boolean reduced;
    private static boolean showBody = true;
    private static long frameTime;
    private static boolean enabled = true;
    private static boolean planning;
    private static boolean projectionReady;
    private static float yaw;
    private static float pitch = DEFAULT_PITCH;
    private static boolean orbiting;
    private static double distance = DEFAULT_DISTANCE;
    private static double zoomTarget = DEFAULT_DISTANCE;
    private static long zoomStarted;
    private static double zoomFrom = DEFAULT_DISTANCE;
    private static boolean zoomRendered = true;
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
                && mc.isWindowActive() && (enabled || rail.moving() || mc.mouseHandler.isMouseGrabbed());
    }

    /** 背包和菜单保留视角，但将所有输入交还原版。 */
    public static boolean active() {
        return (enabled || rail.moving()) && playerCamera(Minecraft.getInstance());
    }

    public static boolean controlsActive() {
        return (enabled || rail.moving()) && inGame();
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
        return enabled && controlsActive() && !planning();
    }

    public static float yaw() {
        return rail.moving() ? visibleYaw : yaw;
    }

    public static float pitch() {
        return rail.moving() ? visiblePitch : pitch;
    }

    public static float fov() {
        return 40.0F;
    }

    public static float distance() {
        return (float) distance;
    }

    /// The camera can survey a factory, but the hands stay with the player.
    /// Leave a quarter of the visible radius beyond the plane under the
    /// cursor. Never request another chunk or change server reach for this.
    static float planLimit(int chunks) {
        return Math.clamp(chunks * 12f, MAX_DISTANCE, SITE_DISTANCE);
    }

    private static float zoomLimit() {
        if (!planning) return MAX_DISTANCE;
        var mc = Minecraft.getInstance();
        return mc == null ? SITE_DISTANCE : planLimit(mc.options.getEffectiveRenderDistance());
    }

    static boolean wholeSite() {
        return planning && distance > MAX_DISTANCE;
    }

    public static void zoom(double steps) {
        if (Double.isFinite(steps) && steps != 0) resumeFollow();
        zoom(steps, System.nanoTime());
    }

    static void zoom(double steps, long now) {
        if (!Double.isFinite(steps) || steps == 0) return;
        aim(Math.clamp(zoomTarget * Math.exp(-steps * ZOOM_PER_STEP), MIN_DISTANCE, zoomLimit()), now);
    }

    private static void aim(double next, long now) {
        if (next == zoomTarget) return;
        // Retarget the distance actually displayed, not an unrendered extrapolation of the old goal.
        // While moving, coalesce inputs until the next frame without resetting its elapsed time.
        if (zoomRendered || distance == zoomTarget) {
            zoomStarted = now;
            zoomFrom = distance;
            zoomRendered = false;
        }
        zoomTarget = next;
    }

    public static float updateDistance() {
        return updateDistance(System.nanoTime());
    }

    static float updateDistance(long now) {
        if (distance != zoomTarget) distance = CameraRail.zoom(zoomFrom, zoomTarget, now - zoomStarted);
        zoomRendered = true;
        return (float) distance;
    }

    private static void setDistance(float value) {
        zoomRendered = true;
        zoomFrom = distance = zoomTarget = value;
    }

    /// Camera.update calculates the lens before the transform. Advance only
    /// once per frame, so quick key reversals never reuse a stale projection.
    public static void beginFrame() {
        var mc = Minecraft.getInstance();
        if (!playerCamera(mc)) {
            rail.reset();
            return;
        }
        if (!enabled && !rail.moving()) return;
        frameTime = System.nanoTime();
        if (planning && zoomTarget > MAX_DISTANCE) {
            // Display settings or the server view distance can change in Plan.
            aim(Math.min(zoomTarget, zoomLimit()), frameTime);
        }
        reduced = WorkshopMotion.reduced();
        boolean finishing = !enabled && rail.moving();
        rail.sample(frameTime, reduced);
        if (finishing && !rail.moving()) {
            // Return input on the same frame as vanilla alignment. There is
            // no interval in which the click ray and the image disagree.
            projectionReady = false;
            syncMouse();
        }
    }

    public static float lens(float vanilla) {
        return rail.fov(enabled ? fov() : vanilla);
    }

    public static CameraRail.Shot frame(Camera camera, float partial) {
        if (!enabled) {
            // This is the true eye pose (including bed, vehicles and F5),
            // already evaluated for this frame by vanilla.
            return rail.align(camera.position(), 0F, camera.yRot(), camera.xRot(), camera.getFov());
        }
        if (reduced) distance = zoomTarget;
        return rail.align(focus(partial), updateDistance(frameTime), yaw, pitch, camera.getFov());
    }

    public static float reach(float desired, float limit) {
        return rail.constrain(desired, limit, frameTime, reduced);
    }

    public static boolean showBody(Camera camera, float partial) {
        var player = Minecraft.getInstance().player;
        // Do not drive through the inside of the local avatar's face.
        showBody = planning || player == null || camera.position().distanceToSqr(player.getEyePosition(partial)) > .5;
        return showBody;
    }

    public static boolean bodyVisible() { return showBody; }

    public static void finishFrame(Camera camera) {
        projectionUpdated();
        if (!active()) return;
        visibleYaw = camera.yRot();
        visiblePitch = camera.xRot();
    }

    private static void cutTo(long duration) {
        var mc = Minecraft.getInstance();
        if (!playerCamera(mc) || mc.gameRenderer == null || WorkshopMotion.reduced()) {
            rail.reset();
            return;
        }
        var camera = mc.gameRenderer.mainCamera();
        if (!camera.isInitialized() || camera.entity() != mc.player) {
            rail.reset();
            return;
        }
        // Capture the last frame that was actually drawn. A new toggle may
        // interrupt a transition, even twice before another rendered frame.
        float boom = active() ? rail.radius() : 0;
        visibleYaw = camera.yRot();
        visiblePitch = camera.xRot();
        var forward = new Vec3(camera.forwardVector());
        if (planning) boom = CameraRail.leavingPlane(boom, forward.y);
        var focus = camera.position().add(forward.scale(boom));
        rail.from(new CameraRail.Shot(focus, boom, visibleYaw, visiblePitch, camera.getFov()),
                System.nanoTime(), duration);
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
        cutTo(CameraRail.MODE);
        enabled = !enabled;
        stopPlan();
        syncMouse();
    }

    static void recenter() {
        if (planning) cutTo(CameraRail.PLAN);
        else rail.reset();
        showBody = true;
        stopPlan();
    }

    private static void restoreFollowRange() {
        // cutTo has already captured the *visible* radius. The shorter
        // destination is the other end of that same interruptible transition.
        if (zoomTarget > MAX_DISTANCE) setDistance(returnDistance);
        else if (distance > MAX_DISTANCE) setDistance((float) zoomTarget);
    }

    private static void stopPlan() {
        if (planning) restoreFollowRange();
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
        // A request to plan during the return trip reverses it.
        cutTo(CameraRail.PLAN);
        enabled = true;
        if (planning) restoreFollowRange();
        else returnDistance = (float) zoomTarget;
        planning = !planning;
        if (planning) {
            // Only the world beneath an active editor can restore a pinned
            // belt. A new scene must not load a stack or read an old route.
            int layer = Mth.floor(position.y);
            var mc = Minecraft.getInstance();
            if (mc != null && mc.level == level) layer = WorkshopPlan.resumeLayer(layer);
            lockedLayer = Math.clamp(layer, level.getMinY(), level.getMaxY());
            previous = center = new Vec3(position.x, lockedLayer, position.z);
        }
    }

    /// A wheel notch or middle-button grab is a fresh request for the orbit.
    /// Reverse from *this* frame instead of swapping the endpoint underneath
    /// an almost finished first-person return.
    private static void resumeFollow() {
        if (enabled || !rail.moving()) return;
        cutTo(CameraRail.MODE);
        enabled = true;
    }

    static void rotateBy(double horizontal, double vertical) {
        if (!Double.isFinite(horizontal) || !Double.isFinite(vertical)) return;
        float nextYaw = (float) Mth.positiveModulo(yaw + horizontal, 360.0);
        if (nextYaw == 360.0F) nextYaw = 0.0F;
        float nextPitch = (float) Math.clamp(pitch + vertical, 25.0, 80.0);
        if (nextYaw == yaw && nextPitch == pitch) return;
        resumeFollow();
        rail.drag(Mth.wrapDegrees(nextYaw - yaw), nextPitch - pitch);
        yaw = nextYaw;
        pitch = nextPitch;
        projectionReady = false;
    }

    public static boolean orbiting() { return orbiting; }

    public static void startOrbit() {
        if (!worldPointer()) return;
        resumeFollow();
        var mc = Minecraft.getInstance();
        WorkshopDock.stopPinning();
        WorkshopMode.releaseWorldInput(mc);
        WorkshopPlan.holdTip();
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
        WorkshopPlan.holdTip();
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
        // A world change is not a view transition across levels.
        planning = false;
        enabled = true;
        yaw = 0.0F;
        pitch = DEFAULT_PITCH;
        setDistance(DEFAULT_DISTANCE);
        recenter();
    }
}
