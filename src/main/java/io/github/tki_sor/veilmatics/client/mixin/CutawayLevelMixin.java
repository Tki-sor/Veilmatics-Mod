package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopCutaway;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
abstract class CutawayLevelMixin {
    @Shadow private ClientLevel level;

    @Inject(method = "setLevel", at = @At("HEAD"))
    private void veilmatics$resetCutaway(CallbackInfo ci) {
        WorkshopCutaway.reset();
    }

    @Inject(method = "extract", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/SectionUpdateTracker;repositionCamera(Lnet/minecraft/core/SectionPos;)V",
        shift = At.Shift.AFTER))
    private void veilmatics$updateCutaway(DeltaTracker delta, Camera camera, float partialTick, CallbackInfo ci) {
        WorkshopCutaway.update(level, camera, (LevelExtractor) (Object) this);
    }

    // Covers globally rendered block entities and meshes awaiting recompilation.
    @Inject(method = "extractVisibleBlockEntities", at = @At("RETURN"))
    private void veilmatics$filterEntities(Camera camera, float partialTick, LevelRenderState state, CallbackInfo ci) {
        int ceiling = WorkshopCutaway.ceiling();
        if (ceiling != Integer.MAX_VALUE) {
            state.blockEntityRenderStates.removeIf(entity -> entity.blockPos.getY() > ceiling);
        }
    }
}
