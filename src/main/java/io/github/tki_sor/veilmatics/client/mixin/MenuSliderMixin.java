package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.FrontierSkin;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(AbstractSliderButton.class)
abstract class MenuSliderMixin {
    @Shadow protected boolean canChangeValue;

    @Redirect(method = "extractWidgetRenderState", require = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIIII)V"))
    private void veilmatics$slider(GuiGraphicsExtractor g, GuiPipeline pipeline, Identifier texture,
                                    int x, int y, int w, int h, int color) {
        if (!FrontierSkin.controls()) {
            g.blitSprite(pipeline, texture, x, y, w, h, color);
        } else if (w == 8) {
            g.fill(x, y + h - 5, x + w, y + h - 1, canChangeValue ? 0xffbd793d : 0xff398078);
            g.fill(x, y + h - 4, x + w, y + h - 1, 0xffffd692);
        } else {
            FrontierSkin.plate(g, (AbstractWidget) (Object) this);
        }
    }
}
