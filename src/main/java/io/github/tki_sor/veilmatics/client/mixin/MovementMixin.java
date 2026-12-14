package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.CameraController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
abstract class MovementMixin extends ClientInput {
    @Inject(method = "tick", at = @At("RETURN"))
    private void veilmatics$screenMovement(CallbackInfo callback) {
        if (!CameraController.controlsActive()) return;
        if (CameraController.planning()) {
            keyPresses = Input.EMPTY;
            moveVector = Vec2.ZERO;
        } else {
            moveVector = CameraController.screenMovement(moveVector, Minecraft.getInstance().player.getYRot());
        }
    }
}
