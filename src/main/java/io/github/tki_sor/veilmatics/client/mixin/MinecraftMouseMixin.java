package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.tki_sor.veilmatics.client.WorkshopPicking;
import io.github.tki_sor.veilmatics.client.WorkshopTarget;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Unique;
import io.github.tki_sor.veilmatics.client.CameraController;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
abstract class MinecraftMouseMixin {
    @Unique private boolean veilmatics$mobAttack;

    @WrapMethod(method = "startAttack")
    private boolean veilmatics$attack(Operation<Boolean> original) {
        var mc = (Minecraft) (Object) this;
        veilmatics$mobAttack = false;
        if (!CameraController.controlsActive() || CameraController.planning() || mc.player.isSpectator()) return original.call();
        if (!CameraController.worldPointer()) return false;
        var hit = WorkshopPicking.attackPick(mc);
        WorkshopTarget.select(mc, hit);
        if (!(hit instanceof EntityHitResult entity)) return original.call();
        veilmatics$mobAttack = true;
        var pointer = mc.hitResult;
        var hover = mc.crosshairPickEntity;
        try {
            mc.hitResult = entity;
            mc.crosshairPickEntity = entity.getEntity();
            return original.call();
        } finally {
            mc.hitResult = pointer;
            mc.crosshairPickEntity = hover;
        }
    }

    // 只放宽 continueAttack 的抓取条件，保留原版物品使用、冷却和松开处理。
    @ModifyExpressionValue(method = "handleKeybinds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/MouseHandler;isMouseGrabbed()Z"))
    private boolean veilmatics$continueAttack(boolean grabbed) {
        return CameraController.active() ? CameraController.worldPointer() && !veilmatics$mobAttack : grabbed;
    }
}
