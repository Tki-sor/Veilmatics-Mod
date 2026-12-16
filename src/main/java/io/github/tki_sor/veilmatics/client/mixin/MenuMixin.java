package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.tki_sor.veilmatics.client.FrontierSkin;
import io.github.tki_sor.veilmatics.client.SettingsTabs;
import io.github.tki_sor.veilmatics.client.PauseLight;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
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

    // These pages cover the entire frame with the opaque foundry art or desk.
    // Leave blur alone on overlay parents, confirmations and the in-game pause menu.
    @WrapWithCondition(method = "extractBackground", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/Screen;extractBlurredBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"))
    private boolean veilmatics$needsBlur(Screen screen, GuiGraphicsExtractor g) {
        if (screen != Minecraft.getInstance().gui.screen() || !FrontierSkin.controls()) return true;
        return !(screen instanceof OptionsScreen || screen instanceof OptionsSubScreen
                || screen.getClass() == PackSelectionScreen.class || screen.getClass() == SelectWorldScreen.class);
    }

    @Inject(method = "extractMenuBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
            at = @At("HEAD"), cancellable = true)
    private void veilmatics$background(GuiGraphicsExtractor g, CallbackInfo ci) {
        Screen screen = (Screen) (Object) this;
        if (!FrontierSkin.themed(screen)) return;
        if (screen instanceof PauseScreen) {
            PauseLight.shade(g, screen);
        } else if (!SettingsTabs.background(screen, g)) {
            FrontierSkin.background(g, screen.width, screen.height);
        }
        ci.cancel();
    }

    /// Keep the desk, labels, tab bar and Done key still. Only the settings body
    /// moves, by an integral number of pixels. The actual controls never move.
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/Renderable;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"))
    private void veilmatics$slide(Renderable part, GuiGraphicsExtractor g, Operation<Void> original) {
        int offset = SettingsTabs.offset((Screen) (Object) this, part);
        if (offset == 0) {
            original.call(part, g);
            return;
        }
        g.pose().pushMatrix();
        try {
            g.pose().translate(offset, 0);
            original.call(part, g);
        } finally {
            g.pose().popMatrix();
        }
    }

    // CreateWorldScreen draws its tab strip and then calls the region overload.
    @Inject(method = "extractMenuBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIII)V",
            at = @At("HEAD"), cancellable = true)
    private void veilmatics$worldTabs(GuiGraphicsExtractor g, int x, int y, int width, int height, CallbackInfo ci) {
        if (!((Object) this instanceof CreateWorldScreen screen) || !FrontierSkin.themed(screen)) return;
        g.enableScissor(x, y, x + width, y + height);
        FrontierSkin.background(g, screen.width, screen.height);
        g.disableScissor();
        ci.cancel();
    }
}
