package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.FrontierCreateScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CreateWorldScreen.class)
abstract class WorldMenuMixin {
    @Inject(method = "openFresh(Lnet/minecraft/client/Minecraft;Ljava/lang/Runnable;)V",
            at = @At("HEAD"), cancellable = true)
    private static void veilmatics$open(Minecraft mc, Runnable close, CallbackInfo ci) {
        if (!mc.isDemo() && mc.gui.screen() instanceof SelectWorldScreen) {
            mc.gui.setScreen(new FrontierCreateScreen(close));
            ci.cancel();
        }
    }
}
