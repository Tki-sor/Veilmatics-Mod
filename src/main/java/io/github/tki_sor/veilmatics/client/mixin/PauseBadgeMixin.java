package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.PauseLight;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ScaledWidgetSprites;
import net.minecraft.client.gui.components.SpriteIconButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/// Both the vanilla contact button and the loader's Mods button call this
/// centering routine. The latter overrides the entirety of extractContents.
@Mixin(ScaledWidgetSprites.class)
abstract class PauseBadgeMixin {
    @Inject(method = "extractCenteredSprite", at = @At("HEAD"), cancellable = true)
    private void veilmatics$badge(AbstractWidget button, GuiGraphicsExtractor gui, CallbackInfo ci) {
        if (button instanceof SpriteIconButton
                && PauseLight.badge((ScaledWidgetSprites) (Object) this, button, gui)) ci.cancel();
    }
}
