package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.FrontierSkin;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(EditBox.class)
abstract class MenuFieldMixin {
    @Redirect(method = "extractWidgetRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private void veilmatics$field(GuiGraphicsExtractor g, GuiPipeline pipeline, Identifier sprite,
                                   int x, int y, int w, int h) {
        if (!FrontierSkin.controls()) {
            g.blitSprite(pipeline, sprite, x, y, w, h);
            return;
        }
        EditBox field = (EditBox) (Object) this;
        g.fill(x, y, x + w, y + h, field.isFocused() ? 0xffffcf8c : field.isHovered() ? 0xff83d9c5 : 0xff497681);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xff05151f);
    }
}
