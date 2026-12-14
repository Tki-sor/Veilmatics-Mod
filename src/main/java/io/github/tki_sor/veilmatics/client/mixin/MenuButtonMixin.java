package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.FrontierSkin;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractButton.class)
abstract class MenuButtonMixin {
    @Inject(method = "extractDefaultSprite", at = @At("HEAD"), cancellable = true)
    private void veilmatics$button(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (!FrontierSkin.controls()) return;
        FrontierSkin.plate(g, (AbstractWidget) (Object) this);
        ci.cancel();
    }
}
