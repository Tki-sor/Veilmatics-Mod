package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import io.github.tki_sor.veilmatics.client.CameraController;
import io.github.tki_sor.veilmatics.client.ModulePlanner;
import io.github.tki_sor.veilmatics.client.ModuleServiceScreen;
import io.github.tki_sor.veilmatics.client.PauseLight;
import io.github.tki_sor.veilmatics.client.WorkshopDock;
import io.github.tki_sor.veilmatics.client.WorkshopPlan;
import io.github.tki_sor.veilmatics.client.WorkshopPicking;
import io.github.tki_sor.veilmatics.client.WorkshopTarget;
import net.minecraft.client.InputType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.world.item.BlockItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseMixin {
    @Shadow private double xpos;
    @Shadow private double ypos;
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;
    @Unique private int veilmatics$consumed;
    @Unique private boolean veilmatics$dock;
    @Unique private double veilmatics$orbitX, veilmatics$orbitY;

    // 原版关闭界面和世界内首次按下都会尝试重新抓取。
    @Inject(method = "grabMouse", at = @At("HEAD"), cancellable = true)
    private void veilmatics$keepPointer(CallbackInfo callback) {
        if (CameraController.active() && !CameraController.orbiting()
                && Minecraft.getInstance().gui.screen() == null) callback.cancel();
    }

    @WrapOperation(method = "releaseMouse", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/InputConstants;releaseMouse(Lcom/mojang/blaze3d/platform/Window;DD)V"))
    private void veilmatics$releaseOrbit(Window window, double x, double y, Operation<Void> original) {
        if (CameraController.orbiting()) {
            CameraController.mouseReleased();
            accumulatedDX = accumulatedDY = 0.0;
            if (CameraController.controlsActive()) {
                x = xpos = Math.clamp(veilmatics$orbitX, 0, Math.max(0, window.getScreenWidth() - 1));
                y = ypos = Math.clamp(veilmatics$orbitY, 0, Math.max(0, window.getScreenHeight() - 1));
            }
        }
        original.call(window, x, y);
    }

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void veilmatics$button(long handle, MouseButtonInfo info, int action, CallbackInfo callback) {
        var mc = Minecraft.getInstance();
        if (handle == 0 || handle != mc.getWindow().handle()) return;
        boolean middle = info.isMiddleMouse();
        if (middle) CameraController.setDragging(false);
        int mask = 1 << info.button();
        boolean consumed = (veilmatics$consumed & mask) != 0;
        veilmatics$consumed &= ~mask;
        if (action == InputConstants.RELEASE) {
            if (middle && CameraController.orbiting()) {
                /// Deliver movement from a complete drag received within one render frame.
                CameraController.orbit(accumulatedDX, accumulatedDY);
                CameraController.stopOrbit();
            }
            if (consumed && !middle) WorkshopPlan.endPin(info.button());
            if (consumed && info.isLeftMouse()) {
                if (veilmatics$dock) WorkshopDock.release();
                else ModulePlanner.mouse(true, true);
                veilmatics$dock = false;
            }
            if (consumed) callback.cancel();
            return;
        }
        if (info.isLeftMouse()) veilmatics$dock = false;
        if (PauseLight.covers(mc)) {
            // Match the eventual release even when the fade has finished by then.
            veilmatics$consumed |= mask;
            callback.cancel();
            return;
        }
        if (!CameraController.active() || mc.gui.screen() != null || mc.gui.overlay() != null) return;
        boolean world = CameraController.worldPointer();
        if (world && ModulePlanner.active() && (info.isLeftMouse() || info.isRightMouse())) {
            veilmatics$consumed |= mask;
            callback.cancel();
            mc.getFramerateLimitTracker().onInputReceived();
            ModulePlanner.mouse(info.isLeftMouse(), false);
            return;
        }
        // 按下时锁定 Ctrl + 使用键，避免松开 Ctrl 后原版队列或长按重试触发放置。
        boolean quickPin = world && CameraController.planning() && info.hasControlDown()
                && mc.options.keyUse.isActiveAndMatches(InputConstants.Type.MOUSE.getOrCreate(info.button()))
                && mc.player.getMainHandItem().getItem() instanceof BlockItem;
        boolean select = world && !quickPin && info.hasControlDown() && info.isLeftMouse() && WorkshopTarget.canPin(mc);
        if (world && !middle && !select && !quickPin && !(info.isLeftMouse() && WorkshopDock.pinning())) return;
        veilmatics$consumed |= mask;
        callback.cancel();
        mc.getFramerateLimitTracker().onInputReceived();
        if (middle && world) {
            WorkshopPlan.abortPin();
            if (CameraController.planning() && info.hasShiftDown()) {
                CameraController.setDragging(true);
            } else {
                veilmatics$orbitX = xpos;
                veilmatics$orbitY = ypos;
                accumulatedDX = accumulatedDY = 0.0;
                CameraController.startOrbit();
            }
        } else if (select) {
            WorkshopPicking.update(mc);
            WorkshopTarget.pin(mc, mc.hitResult);
        } else if (quickPin) {
            WorkshopPlan.beginPin(info.button());
        } else if (world) {
            WorkshopDock.pin();
        } else if (CameraController.controlsActive() && !CameraController.orbiting() && info.isLeftMouse()) {
            veilmatics$dock = true;
            WorkshopDock.click(CameraController.cursorX(), CameraController.cursorY());
        }
    }

    // 世界拖动进入面板后结束该次操作，滑出面板也不恢复长按。
    @Inject(method = "onMove", at = @At("TAIL"))
    private void veilmatics$stopDrag(long handle, double x, double y, double dx, double dy, CallbackInfo callback) {
        var mc = Minecraft.getInstance();
        if (handle == 0 || handle != mc.getWindow().handle()) return;
        if (mc.gui.screen() instanceof ModuleServiceScreen work)
            work.trackHold(MouseHandler.getScaledXPos(mc.getWindow(), x), MouseHandler.getScaledYPos(mc.getWindow(), y));
        CameraController.drag();
        if (CameraController.controlsActive() && !CameraController.worldPointer()) {
            if (CameraController.planning()) WorkshopPlan.abortPin();
            KeyMapping.set(InputConstants.Type.MOUSE.getOrCreate(InputConstants.MOUSE_BUTTON_LEFT), false);
            KeyMapping.set(InputConstants.Type.MOUSE.getOrCreate(InputConstants.MOUSE_BUTTON_RIGHT), false);
        }
    }

    /// Screen changes swallow the first camera delta and controller
    /// navigation ignores another seven GUI pixels. Neither is suitable for
    /// a one-pixel menu gap. Only a changed pointer position yields Tab's
    /// visual ownership; keep the native motion, click and focus paths.
    @Inject(method = "onMove", at = @At("HEAD"))
    private void veilmatics$titlePointer(long handle, double x, double y, double dx, double dy, CallbackInfo callback) {
        var mc = Minecraft.getInstance();
        if (handle == 0 || handle != mc.getWindow().handle() || !mc.getLastInputType().isKeyboard()
                || !mc.isWindowActive() || !(mc.gui.screen() instanceof TitleScreen) || mc.isDemo()
                || mc.gui.overlay() != null || x == xpos && y == ypos) return;
        mc.setLastInputType(InputType.MOUSE);
    }

    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void veilmatics$skipTurn(double elapsed, CallbackInfo callback) {
        if (CameraController.active()) {
            CameraController.orbit(accumulatedDX, accumulatedDY);
            callback.cancel();
        }
    }
}
