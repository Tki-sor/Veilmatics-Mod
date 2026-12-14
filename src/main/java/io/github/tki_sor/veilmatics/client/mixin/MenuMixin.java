package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.FrontierSkin;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
abstract class MenuMixin {
    @Inject(method = "extractPanorama", at = @At("HEAD"), cancellable = true)
    private void veilmatics$skipPanorama(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (FrontierSkin.themed((Screen) (Object) this)) ci.cancel();
    }

    @Inject(method = "extractMenuBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
            at = @At("HEAD"), cancellable = true)
    private void veilmatics$background(GuiGraphicsExtractor g, CallbackInfo ci) {
        Screen screen = (Screen) (Object) this;
        if (!FrontierSkin.themed(screen)) return;
        if (screen instanceof PauseScreen) {
            g.fill(0, 0, screen.width, screen.height, 0x9904121c);
        } else {
            FrontierSkin.background(g, screen.width, screen.height);
        }
        g.fill(0, 0, screen.width, 1, 0xffbf955f);
        ci.cancel();
    }
}
