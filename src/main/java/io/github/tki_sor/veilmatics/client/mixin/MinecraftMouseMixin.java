package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.tki_sor.veilmatics.client.WorkshopPicking;
import io.github.tki_sor.veilmatics.client.WorkshopPlan;
import io.github.tki_sor.veilmatics.client.LoomDraft;
import io.github.tki_sor.veilmatics.client.WorkshopMode;
import io.github.tki_sor.veilmatics.client.WorkshopTarget;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Unique;
import io.github.tki_sor.veilmatics.client.CameraController;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
abstract class MinecraftMouseMixin {
    @Unique private boolean veilmatics$skipMining;

    @WrapMethod(method = "startAttack")
    private boolean veilmatics$attack(Operation<Boolean> original) {
        var mc = (Minecraft) (Object) this;
        veilmatics$skipMining = false;
        if (LoomDraft.attack(mc)) {
            veilmatics$skipMining = true;
            return false;
        }
        if (!CameraController.active() || mc.player.isSpectator()) return original.call();
        if (!CameraController.worldPointer()) return false;
        if (!WorkshopMode.combat()) WorkshopPicking.update(mc);
        var hit = WorkshopMode.combat() ? WorkshopPicking.attackPick(mc) : mc.hitResult;
        if (!CameraController.planning()) WorkshopTarget.select(mc, hit);
        if (!WorkshopMode.allowsAttack(WorkshopMode.combat(), hit.getType(),
                mc.player.getMainHandItem().has(DataComponents.PIERCING_WEAPON))) {
            veilmatics$skipMining = true;
            return false;
        }
        if (!(hit instanceof EntityHitResult entity)) return original.call();
        veilmatics$skipMining = true;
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

    /// 只观察原版快捷栏按键落到的选槽，不接管滚轮、背包或服务端同步。
    @WrapOperation(method = "handleKeybinds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Inventory;setSelectedSlot(I)V"))
    private void veilmatics$refill(Inventory inventory, int target, Operation<Void> original) {
        int source = WorkshopPlan.refillSource(inventory, target);
        original.call(inventory, target);
        WorkshopPlan.finishRefill(inventory, source, target);
    }

    // 只放宽 continueAttack 的抓取条件，保留原版物品使用、冷却和松开处理。
    @ModifyExpressionValue(method = "handleKeybinds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/MouseHandler;isMouseGrabbed()Z"))
    private boolean veilmatics$continueAttack(boolean grabbed) {
        return !veilmatics$skipMining && (CameraController.active()
                ? CameraController.worldPointer() && !WorkshopMode.combat() : grabbed);
    }
}
