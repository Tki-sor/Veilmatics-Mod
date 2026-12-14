package io.github.tki_sor.veilmatics.client.mixin;

import com.mojang.realmsclient.gui.screens.RealmsNotificationsScreen;
import io.github.tki_sor.veilmatics.client.FrontierSkin;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.ClientHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScreen.class)
abstract class TitleMixin extends Screen {
    @Shadow private RealmsNotificationsScreen realmsNotificationsScreen;

    protected TitleMixin(Component title) { super(title); }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void veilmatics$cover(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (minecraft.isDemo()) return;
        FrontierSkin.cover(g, width, height);
        super.extractRenderState(g);
        ClientHooks.renderMainMenu((TitleScreen) (Object) this, g, font, width, height, 255);
        if (realmsNotificationsScreen != null) realmsNotificationsScreen.extractRenderState(g);
        ci.cancel();
    }
}
