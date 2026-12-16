package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.tki_sor.veilmatics.client.PauseLight;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ScaledWidgetSprites;
import net.minecraft.client.gui.components.SpriteIconButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SpriteIconButton.class)
abstract class PauseBadgeMixin {
    @WrapWithCondition(method = "extractContents", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ScaledWidgetSprites;extractCenteredSprite(Lnet/minecraft/client/gui/components/AbstractWidget;Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"))
    private boolean veilmatics$badge(ScaledWidgetSprites set, AbstractWidget button, GuiGraphicsExtractor gui) {
        return !PauseLight.badge(set, button, gui);
    }
}
