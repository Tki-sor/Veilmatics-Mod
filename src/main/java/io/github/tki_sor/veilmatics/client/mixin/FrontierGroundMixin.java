package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.FrontierSpawn;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelLoadTracker.class)
abstract class FrontierGroundMixin {
    // The elevated workshop camera and the camp floor can occupy different sections.
    @Inject(method = "isLevelReady", at = @At("RETURN"), cancellable = true)
    private void veilmaticsWaitForGround(CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValueZ()) return;
        var mc = Minecraft.getInstance();
        if (FrontierSpawn.loading(mc.getSingleplayerServer()) && mc.player != null
                && !mc.levelRenderer.isSectionCompiledAndVisible(mc.player.blockPosition().below(), 500L)) {
            result.setReturnValue(false);
        }
    }
}
