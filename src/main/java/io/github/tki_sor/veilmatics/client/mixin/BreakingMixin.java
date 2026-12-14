package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.CameraController;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
abstract class BreakingMixin {
    @Shadow public abstract void stopDestroyBlock();

    // 空格的下层支撑面只用于放置，按住左键移入空格也要中止之前的挖掘。
    @Inject(method = {"startDestroyBlock", "continueDestroyBlock"}, at = @At("HEAD"), cancellable = true)
    private void veilmatics$guardBreaking(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (CameraController.controlsActive() && CameraController.planning() && pos.getY() != CameraController.layer()) {
            stopDestroyBlock();
            cir.setReturnValue(false);
        }
    }
}
