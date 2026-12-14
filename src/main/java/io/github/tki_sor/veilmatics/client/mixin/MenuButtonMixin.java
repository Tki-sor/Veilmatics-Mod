package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.tki_sor.veilmatics.client.FrontierControls;
import io.github.tki_sor.veilmatics.client.FrontierSkin;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.reporting.DraftIconButton;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractButton.class)
abstract class MenuButtonMixin implements FrontierSkin.Paintable, FrontierSkin.Background {
    @Shadow private Supplier<Boolean> overrideRenderHighlightedSprite;
    @Unique private BiConsumer<GuiGraphicsExtractor, AbstractWidget> veilmatics$painter;
    @Unique private boolean veilmatics$backgroundOnly;
    @Unique private boolean veilmatics$labelDrawn;
    @Unique private long veilmatics$releaseAt;

    @Override
    public void veilmatics$paint(BiConsumer<GuiGraphicsExtractor, AbstractWidget> painter) {
        veilmatics$painter = painter;
        veilmatics$backgroundOnly = false;
    }

    @Override
    public void veilmatics$back(BiConsumer<GuiGraphicsExtractor, AbstractWidget> painter) {
        veilmatics$painter = painter;
        veilmatics$backgroundOnly = true;
    }

    @Inject(method = "keyPressed", at = @At("RETURN"))
    private void veilmatics$press(KeyEvent event, CallbackInfoReturnable<Boolean> ci) {
        if (ci.getReturnValueZ()) veilmatics$releaseAt = Util.getMillis() + 100;
    }

    @Override
    public boolean veilmatics$keyDown() {
        return veilmatics$releaseAt != 0 && Util.getMillis() < veilmatics$releaseAt;
    }

    @WrapWithCondition(method = "extractWidgetRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/AbstractButton;extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"))
    private boolean veilmatics$contents(AbstractButton button, GuiGraphicsExtractor g) {
        veilmatics$labelDrawn = false;
        if (veilmatics$painter == null || veilmatics$backgroundOnly || !FrontierSkin.controls()) return true;
        if (button instanceof DraftIconButton && Minecraft.getInstance().getReportingContext().getDraftReport() != null) return true;
        veilmatics$painter.accept(g, button);
        return false;
    }

    // Only replace vanilla's default sprite. A cycle with its own sprite, loading
    // animation, or a mod-supplied highlight still takes its original path.
    @Inject(method = "extractDefaultSprite", at = @At("HEAD"), cancellable = true)
    private void veilmatics$button(GuiGraphicsExtractor g, CallbackInfo ci) {
        AbstractWidget button = (AbstractWidget) (Object) this;
        if (veilmatics$backgroundOnly && veilmatics$painter != null && FrontierSkin.controls()) {
            veilmatics$painter.accept(g, button);
        } else {
            if (overrideRenderHighlightedSprite != null || !FrontierSkin.controls(button)) return;
            veilmatics$labelDrawn = FrontierControls.button(g, button);
        }
        ci.cancel();
    }

    @Inject(method = "extractDefaultLabel", at = @At("HEAD"), cancellable = true)
    private void veilmatics$label(ActiveTextCollector output, CallbackInfo ci) {
        if (veilmatics$labelDrawn) ci.cancel();
    }
}
