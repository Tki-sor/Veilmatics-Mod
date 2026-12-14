package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.tki_sor.veilmatics.client.FrontierSkin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.options.controls.KeyBindsList;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(KeyBindsList.KeyEntry.class)
abstract class MenuBindingNameMixin {
    @Shadow @Final private Button changeButton;

    @WrapWithCondition(method = "extractContent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
    private boolean veilmatics$name(GuiGraphicsExtractor g, Font font, Component name, int x, int y, int color) {
        // Leave space for NeoForge's 3px conflict stripe beside the binding.
        int right = changeButton.getX() - 9;
        if (right <= x || font.width(name) <= right - x
                || !(Minecraft.getInstance().gui.screen() instanceof KeyBindsScreen screen)
                || !FrontierSkin.themed(screen)) return true;
        g.textRenderer(GuiGraphicsExtractor.HoveredTextEffects.NONE)
                .acceptScrollingWithDefaultCenter(name, x, right, y - 2, y + 9);
        return false;
    }
}
