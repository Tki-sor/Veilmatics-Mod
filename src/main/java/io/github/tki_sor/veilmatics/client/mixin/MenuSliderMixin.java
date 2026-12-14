package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.FrontierControls;
import io.github.tki_sor.veilmatics.client.FrontierSkin;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractSliderButton.class)
abstract class MenuSliderMixin {
    @Shadow protected double value;
    @Shadow protected boolean canChangeValue;
    @Shadow protected boolean dragging;
    @Shadow protected abstract void handleCursor(GuiGraphicsExtractor graphics);

    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    private void veilmatics$slider(GuiGraphicsExtractor g, CallbackInfo ci) {
        var slider = (AbstractSliderButton) (Object) this;
        if (!FrontierSkin.controls(slider) || slider.getHeight() < 18 || slider.getWidth() < 48) return;
        FrontierControls.slider(g, slider, value, canChangeValue, dragging);
        handleCursor(g);
        ci.cancel();
    }
}
