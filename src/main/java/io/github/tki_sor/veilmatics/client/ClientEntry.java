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
    static final KeyMapping MODULE = key("module", InputConstants.KEY_M);
    static final KeyMapping ANCHOR = key("anchor", InputConstants.KEY_G);
    static final KeyMapping AXIS = key("axis", InputConstants.KEY_R);
    static final KeyMapping PRECISION = key("precision", InputConstants.KEY_N);
    static final KeyMapping REVERSE = key("reverse", InputConstants.KEY_Y);
    static final KeyMapping DECREASE = key("decrease", InputConstants.KEY_LBRACKET);
    static final KeyMapping INCREASE = key("increase", InputConstants.KEY_RBRACKET);
    static final KeyMapping UNDO = key("undo", InputConstants.KEY_BACKSPACE);
    static final KeyMapping CLEAR = key("clear", InputConstants.KEY_DELETE);
    static final KeyMapping CONFIRM = key("confirm", InputConstants.KEY_RETURN);
    private static final Set<KeyMapping> HELD = new HashSet<>();

    private static boolean quickPinHeld;
    private static boolean hadControls;

    private ClientEntry() {}

    private static WorkshopReach.Mode sentMode;
    private static net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> sentDimension;

    @SubscribeEvent
    public static void syncReach(ClientTickEvent.Post event) {
        syncPlacement();
    }

    /// The plan can acquire its first anchor between client ticks. Flush the
    /// new basis before vanilla sends the corresponding use-on packet.
    public static void syncPlacement() {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        var bearing = CameraController.active() ? PlanPlacement.direction(mc.player) : null;
        if (sentMode == null || sentMode.bearing() != bearing || sentDimension != mc.level.dimension()) {
            sentDimension = mc.level.dimension();
            sentMode = new WorkshopReach.Mode(bearing);
            ClientPacketDistributor.sendToServer(sentMode);
        }
    }

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.veilmatics." + name, KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYBOARD, code, CATEGORY);
    }

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        WorkshopReach.predict(player -> player == Minecraft.getInstance().player && CameraController.active()
                ? PlanPlacement.direction(player) : null);
        event.registerCategory(CATEGORY);
        event.register(TOGGLE);
        event.register(PLAN);
        event.register(MODE);
        event.register(MODULE);
        event.register(ANCHOR);
        event.register(AXIS);
        event.register(REVERSE);
        event.register(PRECISION);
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
        if (quickPinHeld && !Minecraft.getInstance().options.keyUse.isDown()) {
            WorkshopPlan.endPin(-1);
            quickPinHeld = false;
        }
        boolean toggle = pressed(TOGGLE);
        boolean plan = pressed(PLAN);
        boolean mode = pressed(MODE);
        boolean module = pressed(MODULE);
        boolean anchor = pressed(ANCHOR);
        boolean axis = pressed(AXIS);
        boolean reverse = pressed(REVERSE);
        boolean guide = pressed(PRECISION);
        boolean decrease = pressed(DECREASE);
        boolean increase = pressed(INCREASE);
        boolean undo = pressed(UNDO);
        boolean clear = pressed(CLEAR);
        boolean confirm = pressed(CONFIRM);
        if (!controls || toggle || plan || mode || module || clear || undo || axis || anchor
                || reverse || guide || increase || decrease || confirm) WorkshopDock.interrupt();
        if (toggle || plan || clear || confirm || !WorkshopDock.pinning()) WorkshopDock.stopPinning();
        if (!CameraController.inGame()) {
            CameraController.stopPan();
            return;
        }
        if (toggle) CameraController.toggle();
        if (!toggle && !plan && !module && LoomDraft.keys(guide, reverse, decrease, increase, axis)) reverse = false;
        if (!CameraController.active()) return;
        var mc = Minecraft.getInstance();
        if (plan) CameraController.togglePlan(mc.player.position(), mc.level);
        else if (module && !toggle) ModulePlanner.toggle();
        else if (mode && !toggle && !ModulePlanner.active()) WorkshopMode.toggle(mc);
        if (CameraController.planning()) {
            if (ModulePlanner.active()) ModulePlanner.keys(clear, undo, anchor, axis, decrease, increase, confirm);
            else if (clear) { if (!WorkshopDock.submitted()) WorkshopPlan.clear(); }
            else if (undo) WorkshopPlan.undo();
            else {
                if (axis) WorkshopPlan.toggleAxis();
                if (reverse) WorkshopPlan.reverseBelt();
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
        } else if (!WorkshopMode.combat() && WorkshopPlan.belt()) {
            if (clear) WorkshopPlan.clear();
            else if (axis) WorkshopPlan.toggleAxis();
        }
    }

    @SubscribeEvent
    public static void updatePlan(ClientTickEvent.Post event) {
        WorkshopGait.settle();
        ModulePlanner.tick();
        if (!ModulePlanner.active()) WorkshopPlan.tick();
        LoomDraft.update();
    }

    // handleKeybinds 先于本帧 Camera.update，避免在切换时用上一帧的射线交互。
    @SubscribeEvent
    public static void guardProjection(InputEvent.InteractionKeyMappingTriggered event) {
        if ((ModulePlanner.active() && CameraController.controlsActive())
                || (!CameraController.projectionReady() && CameraController.inGame())
                || (CameraController.active() && !CameraController.worldPointer())) {
            event.setSwingHand(false);
            event.setCanceled(true);
        } else if (event.isUseItem() && CameraController.controlsActive() && CameraController.planning()
                && Minecraft.getInstance().options.keyUse.getKey().getType() != InputConstants.Type.MOUSE
                && (quickPinHeld || InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL))
                && Minecraft.getInstance().player.getMainHandItem().getItem() instanceof BlockItem) {
            // Prevent vanilla held-use repeats from pinning every cell crossed.
            if (!quickPinHeld) WorkshopPlan.beginPin(-1);
            quickPinHeld = true;
            event.setSwingHand(false);
            event.setCanceled(true);
        } else if (event.isUseItem() && LoomDraft.use(Minecraft.getInstance())) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void respawn(ClientPlayerNetworkEvent.Clone event) {
        sentMode = null;
        hadControls = quickPinHeld = false;
        WorkshopMode.reset();
        LoomDraft.reset();
        WorkshopTarget.clear();
        WorkshopDock.stopPinning();
        ModulePlanner.reset();
        WorkshopPlan.reset();
        CameraController.recenter();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        sentMode = null;
        hadControls = quickPinHeld = false;
        WorkshopMode.reset();
        LoomDraft.reset();
        WorkshopTarget.clear();
        WorkshopDock.stopPinning();
        ModulePlanner.reset();
        WorkshopPlan.reset();
        HELD.clear();
        CameraController.reset();
    }
}
