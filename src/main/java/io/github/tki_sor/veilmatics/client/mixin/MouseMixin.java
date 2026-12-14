package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.CameraController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseMixin {
    @Shadow private boolean ignoreFirstMove;

    // tick 拾取和点击先于 handleAccumulatedMovement。按原版抓取分支的条件即时更新光标，
    // 保留原版位移累计、活动检测和每帧清零。
    @Inject(method = "onMove", at = @At("HEAD"))
    private void veilmatics$moveCursor(long handle, double x, double y, double dx, double dy, CallbackInfo callback) {
        if (!ignoreFirstMove && handle != 0L && CameraController.controlsActive()
                && handle == Minecraft.getInstance().getWindow().handle()) {
            CameraController.moveCursor(dx, dy);
        }
    }

    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void veilmatics$skipTurn(double elapsed, CallbackInfo callback) {
        if (CameraController.controlsActive()) callback.cancel();
    }
}
