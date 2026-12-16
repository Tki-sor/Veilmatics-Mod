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
    @Shadow private float getMaxZoom(float distance) { throw new AssertionError(); }

    @Inject(method = "update", at = @At("HEAD"))
    private void veilmatics$advance(DeltaTracker tracker, CallbackInfo callback) {
        CameraController.beginFrame();
    }

    // Interpolate the actual vanilla lens, including run, status and options.
    // The same lens is then used for the frustum, near plane and cursor ray.
    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void veilmatics$projection(float partialTicks, CallbackInfoReturnable<Float> callback) {
        if (CameraController.active()) {
            callback.setReturnValue(CameraController.lens(callback.getReturnValue()));
        }
    }

    @Inject(method = "alignWithEntity", at = @At("RETURN"))
    private void veilmatics$align(float partialTicks, CallbackInfo callback) {
        if (!CameraController.active()) return;
        var camera = (Camera) (Object) this;
        var shot = CameraController.frame(camera, partialTicks);
        setRotation(shot.yaw(), shot.pitch(), 0F);
        setPosition(shot.target());
        // Let vanilla trace all the corners of the near plane. A cut view
        // cannot use the hidden roof as an occluder or collide with the
        // hardware at its freely movable construction-plane focus.
        float limit = shot.radius();
        if (limit > 0 && !CameraController.planning()) limit = getMaxZoom(limit);
        move(-CameraController.reach(shot.radius(), limit), 0F, 0F);
        detached = CameraController.showBody(camera, partialTicks);
    }

    @Inject(method = "update", at = @At("TAIL"))
    private void veilmatics$projectionReady(DeltaTracker tracker, CallbackInfo callback) {
        var camera = (Camera) (Object) this;
        if (camera.isInitialized()) CameraController.finishFrame(camera);
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void veilmatics$detach(CameraRenderState state, DeltaTracker tracker, CallbackInfo callback) {
        if (CameraController.active()) state.isFirstPerson = !detached;
    }
}

// The hands and view bobbing read this snapshot independently of Camera.detached.
@Mixin(Options.class)
abstract class OptionsRenderStateMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void veilmatics$thirdPerson(OptionsRenderState state, CallbackInfo callback) {
        if (CameraController.active()) {
            state.cameraType = CameraController.bodyVisible() ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON;
            state.bobView = false;
            state.damageTiltStrength = 0.0;
            state.screenEffectScale = 0.0F;
        }
    }
}
