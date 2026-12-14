package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.WorkshopReach;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.Vec2;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

/** 仅在物理客户端注册相机快捷键和滚轮处理。 */
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class ClientEntry {
    private static final KeyMapping.Category CATEGORY =
            new KeyMapping.Category(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "camera"));
    public static final KeyMapping TOGGLE = key("toggle", InputConstants.KEY_V);
    public static final KeyMapping MODE = key("mode", InputConstants.KEY_H);
    public static final KeyMapping PLAN = key("plan", InputConstants.KEY_B);
    public static final KeyMapping LEFT = key("left", InputConstants.KEY_Z);
    public static final KeyMapping RIGHT = key("right", InputConstants.KEY_X);
    static final KeyMapping ANCHOR = key("anchor", InputConstants.KEY_G);
    static final KeyMapping AXIS = key("axis", InputConstants.KEY_R);
    static final KeyMapping DECREASE = key("decrease", InputConstants.KEY_LBRACKET);
    static final KeyMapping INCREASE = key("increase", InputConstants.KEY_RBRACKET);
    static final KeyMapping UNDO = key("undo", InputConstants.KEY_BACKSPACE);
    static final KeyMapping CLEAR = key("clear", InputConstants.KEY_DELETE);
    static final KeyMapping CONFIRM = key("confirm", InputConstants.KEY_RETURN);
    private static final Set<KeyMapping> HELD = new HashSet<>();

    private static boolean quickPinHeld;
    private static boolean hadControls;

    private ClientEntry() {}

    private static Boolean sentMode;

    @SubscribeEvent
    public static void syncReach(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        boolean active = CameraController.active();
        if (sentMode == null || sentMode != active) {
            ClientPacketDistributor.sendToServer(new WorkshopReach.Mode(active));
            sentMode = active;
        }
    }

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.veilmatics." + name, KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYBOARD, code, CATEGORY);
    }

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        event.register(TOGGLE);
        event.register(PLAN);
        event.register(MODE);
        event.register(LEFT);
        event.register(RIGHT);
        event.register(ANCHOR);
        event.register(AXIS);
        event.register(DECREASE);
        event.register(INCREASE);
        event.register(UNDO);
        event.register(CLEAR);
        event.register(CONFIRM);
    }

    private static boolean pressed(KeyMapping key) {
        boolean clicked = key.consumeClick();
        while (key.consumeClick()) {
            // 长按时忽略系统自动重复事件。
        }
        boolean wasHeld = HELD.remove(key);
        if (key.isDown()) HELD.add(key);
        return clicked && !wasHeld;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Pre event) {
        CameraController.syncMouse();
        boolean controls = CameraController.controlsActive();
        if (hadControls && !controls && CameraController.active()) WorkshopMode.interrupt(Minecraft.getInstance());
        hadControls = controls;
        if (!Minecraft.getInstance().options.keyUse.isDown()) quickPinHeld = false;
        boolean toggle = pressed(TOGGLE);
        boolean plan = pressed(PLAN);
        boolean mode = pressed(MODE);
        boolean left = pressed(LEFT);
        boolean right = pressed(RIGHT);
        boolean anchor = pressed(ANCHOR);
        boolean axis = pressed(AXIS);
        boolean decrease = pressed(DECREASE);
        boolean increase = pressed(INCREASE);
        boolean undo = pressed(UNDO);
        boolean clear = pressed(CLEAR);
        boolean confirm = pressed(CONFIRM);
        if (toggle || plan || clear || confirm || !WorkshopDock.pinning()) WorkshopDock.stopPinning();
        if (!CameraController.inGame()) {
            CameraController.stopPan();
            return;
        }
        if (toggle) CameraController.toggle();
        if (!CameraController.active()) return;
        var mc = Minecraft.getInstance();
        if (plan) CameraController.togglePlan(mc.player.position(), mc.level);
        else if (mode && !toggle) WorkshopMode.toggle(mc);
        if (left) CameraController.rotate(-1);
        if (right) CameraController.rotate(1);
        // 水平放置方向由原版玩家朝向决定。不要把俯视镜头的俯角写入玩家。
        if (mc.player.getYRot() != CameraController.yaw() && !mc.player.isPassenger()) {
            mc.player.setYRot(CameraController.yaw());
            mc.player.setYHeadRot(CameraController.yaw());
        }
        if (CameraController.planning()) {
            if (clear) WorkshopPlan.clear();
            else if (undo) WorkshopPlan.undo();
            else {
                if (axis) WorkshopPlan.toggleAxis();
                if (decrease != increase) WorkshopPlan.adjustSpacing(increase ? 1 : -1);
                if (CameraController.projectionReady()) {
                    if (anchor) WorkshopPlan.addAnchor();
                    if (confirm) WorkshopPlan.confirm();
                }
            }
            var keys = mc.options;
            int x = (keys.keyLeft.isDown() ? 1 : 0) - (keys.keyRight.isDown() ? 1 : 0);
            int y = (keys.keyUp.isDown() ? 1 : 0) - (keys.keyDown.isDown() ? 1 : 0);
            CameraController.pan(new Vec2(x, y));
        }
    }

    @SubscribeEvent
    public static void updatePlan(ClientTickEvent.Post event) {
        WorkshopPlan.tick();
    }

    @SubscribeEvent
    public static void scroll(InputEvent.MouseScrollingEvent event) {
        if (!CameraController.controlsActive() || event.getAccumulatedScrollY() == 0) return;
        if (InputConstants.isKeyDown(InputConstants.KEY_LCONTROL) || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL)) return;
        CameraController.scroll(event.getAccumulatedScrollY(),
                InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT),
                Minecraft.getInstance().level);
        event.setCanceled(true);
    }

    // handleKeybinds 先于本帧 Camera.update，避免在切换时用上一帧的射线交互。
    @SubscribeEvent
    public static void guardProjection(InputEvent.InteractionKeyMappingTriggered event) {
        if ((!CameraController.projectionReady() && CameraController.inGame())
                || (CameraController.active() && !CameraController.worldPointer())) {
            event.setSwingHand(false);
            event.setCanceled(true);
        } else if (event.isUseItem() && CameraController.controlsActive() && CameraController.planning()
                && Minecraft.getInstance().options.keyUse.getKey().getType() != InputConstants.Type.MOUSE
                && (quickPinHeld || InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL))
                && Minecraft.getInstance().player.getMainHandItem().getItem() instanceof BlockItem) {
            // Prevent vanilla held-use repeats from pinning every cell crossed.
            if (!quickPinHeld) WorkshopPlan.addAnchor();
            quickPinHeld = true;
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void respawn(ClientPlayerNetworkEvent.Clone event) {
        sentMode = null;
        hadControls = quickPinHeld = false;
        WorkshopMode.reset();
        WorkshopTarget.clear();
        WorkshopDock.stopPinning();
        WorkshopPlan.reset();
        CameraController.recenter();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        sentMode = null;
        hadControls = quickPinHeld = false;
        WorkshopMode.reset();
        WorkshopTarget.clear();
        WorkshopDock.stopPinning();
        WorkshopPlan.reset();
        HELD.clear();
        CameraController.reset();
    }
}
