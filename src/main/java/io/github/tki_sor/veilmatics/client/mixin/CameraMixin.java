package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.CameraController;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow private boolean detached;
    @Shadow protected abstract void setRotation(float yaw, float pitch, float roll);
    @Shadow protected abstract void setPosition(Vec3 position);
    @Shadow protected abstract void move(float forwards, float up, float right);

    // Camera.update builds the projection before aligning and preparing the cull frustum.
    @Inject(method = "calculateFov", at = @At("HEAD"), cancellable = true)
    private void veilmatics$projection(float partialTicks, CallbackInfoReturnable<Float> callback) {
        if (CameraController.active()) {
            callback.setReturnValue(CameraController.fov());
        }
    }

    @Inject(method = "alignWithEntity", at = @At("HEAD"), cancellable = true)
    private void veilmatics$align(float partialTicks, CallbackInfo callback) {
        if (!CameraController.active()) {
            return;
        }
        detached = true;
        setRotation(CameraController.yaw(), CameraController.pitch(), 0.0F);
        setPosition(CameraController.focus(partialTicks));
        move(-CameraController.updateDistance(), 0.0F, 0.0F);
        callback.cancel();
    }

    @Inject(method = "update", at = @At("TAIL"))
    private void veilmatics$projectionReady(DeltaTracker tracker, CallbackInfo callback) {
        if (((Camera) (Object) this).isInitialized()) {
            CameraController.projectionUpdated();
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void veilmatics$detach(CameraRenderState state, DeltaTracker tracker, CallbackInfo callback) {
        if (CameraController.active()) {
            state.isFirstPerson = false;
        }
    }
}

// Hand rendering and view bobbing read this snapshot independently of Camera.detached.
@Mixin(Options.class)
abstract class OptionsRenderStateMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void veilmatics$thirdPerson(OptionsRenderState state, CallbackInfo callback) {
        if (CameraController.active()) {
            state.cameraType = CameraType.THIRD_PERSON_BACK;
            state.bobView = false;
            state.damageTiltStrength = 0.0;
            state.screenEffectScale = 0.0F;
        }
    }
}
