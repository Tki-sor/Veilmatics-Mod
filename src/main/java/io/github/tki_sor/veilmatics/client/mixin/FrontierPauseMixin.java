package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.FrontierPause;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PauseScreen.class)
abstract class FrontierPauseMixin extends Screen {
    @Unique private FrontierPause veilmatics$panel;

    protected FrontierPauseMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("RETURN"))
    private void veilmatics$layout(CallbackInfo ci) {
        veilmatics$panel = FrontierPause.arrange((PauseScreen) (Object) this, this::removeWidget);
    }

    @Inject(method = "extractBackground", at = @At("RETURN"))
    private void veilmatics$draw(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (veilmatics$panel != null) veilmatics$panel.draw(graphics);
    }
}
