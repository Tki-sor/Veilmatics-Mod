package io.github.tki_sor.veilmatics.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.client.CameraController;
import io.github.tki_sor.veilmatics.client.WorkshopDock;
import io.github.tki_sor.veilmatics.client.WorkshopPlan;
import io.github.tki_sor.veilmatics.client.WorkshopPicking;
import io.github.tki_sor.veilmatics.client.WorkshopTarget;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.world.item.BlockItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseMixin {
    @Unique private int veilmatics$consumed;

    // 原版关闭界面和世界内首次按下都会尝试重新抓取。
    @Inject(method = "grabMouse", at = @At("HEAD"), cancellable = true)
    private void veilmatics$keepPointer(CallbackInfo callback) {
        if (CameraController.active() && Minecraft.getInstance().gui.screen() == null) callback.cancel();
    }

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void veilmatics$button(long handle, MouseButtonInfo info, int action, CallbackInfo callback) {
        var mc = Minecraft.getInstance();
        if (handle == 0 || handle != mc.getWindow().handle()) return;
        if (info.isMiddleMouse()) CameraController.setDragging(false);
        int mask = 1 << info.button();
        boolean consumed = (veilmatics$consumed & mask) != 0;
        veilmatics$consumed &= ~mask;
        if (action == InputConstants.RELEASE) {
            if (consumed) callback.cancel();
            return;
        }
        if (!CameraController.active() || mc.gui.screen() != null || mc.gui.overlay() != null) return;
        boolean world = CameraController.worldPointer();
        boolean drag = world && info.isMiddleMouse() && CameraController.planning();
        // 按下时锁定 Ctrl + 使用键，避免松开 Ctrl 后原版队列或长按重试触发放置。
        boolean quickPin = world && CameraController.planning() && info.hasControlDown()
                && mc.options.keyUse.isActiveAndMatches(InputConstants.Type.MOUSE.getOrCreate(info.button()))
                && mc.player.getMainHandItem().getItem() instanceof BlockItem;
        boolean select = world && !CameraController.planning() && info.hasControlDown() && info.isLeftMouse();
        if (world && !select && !quickPin && !drag && !(info.isLeftMouse() && WorkshopDock.pinning())) return;
        veilmatics$consumed |= mask;
        callback.cancel();
        mc.getFramerateLimitTracker().onInputReceived();
        if (select) {
            WorkshopPicking.update(mc);
            WorkshopTarget.select(mc, mc.hitResult);
        } else if (quickPin) {
            WorkshopPlan.addAnchor();
        } else if (drag) {
            CameraController.setDragging(true);
        } else if (world) {
            WorkshopDock.pin();
        } else if (CameraController.controlsActive() && info.isLeftMouse()) {
            WorkshopDock.click(CameraController.cursorX(), CameraController.cursorY());
        }
    }

    // 世界拖动进入面板后结束该次操作，滑出面板也不恢复长按。
    @Inject(method = "onMove", at = @At("TAIL"))
    private void veilmatics$stopDrag(long handle, double x, double y, double dx, double dy, CallbackInfo callback) {
        var mc = Minecraft.getInstance();
        if (handle == 0 || handle != mc.getWindow().handle()) return;
        CameraController.drag();
        if (CameraController.controlsActive() && !CameraController.worldPointer()) {
            KeyMapping.set(InputConstants.Type.MOUSE.getOrCreate(InputConstants.MOUSE_BUTTON_LEFT), false);
            KeyMapping.set(InputConstants.Type.MOUSE.getOrCreate(InputConstants.MOUSE_BUTTON_RIGHT), false);
        }
    }

    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void veilmatics$skipTurn(double elapsed, CallbackInfo callback) {
        if (CameraController.active()) callback.cancel();
    }
}
