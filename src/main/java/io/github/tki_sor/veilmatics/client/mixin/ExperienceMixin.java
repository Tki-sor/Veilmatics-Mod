package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopVitals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.contextualbar.ExperienceBar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/// Only the XP implementation, never the vehicle jump or player locator bars.
@Mixin(ExperienceBar.class)
abstract class ExperienceMixin {
    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    private void veilmatics$experience(GuiGraphicsExtractor g, CallbackInfo ci) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        if (player.getXpNeededForNextLevel() > 0) {
            WorkshopVitals.experience(g, player.experienceProgress, player.experienceLevel);
        }
        ci.cancel();
    }
}
