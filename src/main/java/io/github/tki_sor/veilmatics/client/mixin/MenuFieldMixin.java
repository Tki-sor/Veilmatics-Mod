package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.tki_sor.veilmatics.client.FrontierSkin;
import java.util.function.BiConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EditBox.class)
abstract class MenuFieldMixin implements FrontierSkin.Background {
    @Unique private BiConsumer<GuiGraphicsExtractor, AbstractWidget> veilmatics$painter;

    @Override
    public void veilmatics$back(BiConsumer<GuiGraphicsExtractor, AbstractWidget> painter) {
        veilmatics$painter = painter;
    }

    @WrapWithCondition(method = "extractWidgetRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private boolean veilmatics$field(GuiGraphicsExtractor g, GuiPipeline pipeline, Identifier sprite,
                                      int x, int y, int w, int h) {
        EditBox field = (EditBox) (Object) this;
        if (!FrontierSkin.controls(field)) return true;
        if (veilmatics$painter != null) {
            veilmatics$painter.accept(g, field);
            return false;
        }
        int lip = field.capturesInput() ? 0xffffb454 : field.isHighlighted() ? 0xffe9c88b : 0xff83694e;
        g.fill(x, y, x + w, y + h, 0xff110e10);
        g.fill(x + 1, y + 2, x + w - 1, y + h - 1, field.active ? 0xff221e20 : 0xff332e2e);
        g.fill(x, y + h - 1, x + w, y + h, lip);
        if (field.isFocused()) g.outline(x, y, w, h, lip);
        return false;
    }
}
