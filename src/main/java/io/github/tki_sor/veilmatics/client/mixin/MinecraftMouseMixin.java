package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.tki_sor.veilmatics.client.CameraController;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
abstract class MinecraftMouseMixin {
    // 只放宽 continueAttack 的抓取条件，保留原版物品使用、冷却和松开处理。
    @ModifyExpressionValue(method = "handleKeybinds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/MouseHandler;isMouseGrabbed()Z"))
    private boolean veilmatics$continueAttack(boolean grabbed) {
        return CameraController.active() ? CameraController.worldPointer() : grabbed;
    }
}
