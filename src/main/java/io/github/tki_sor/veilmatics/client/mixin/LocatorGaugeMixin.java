package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopFinish;
import net.minecraft.client.gui.contextualbar.LocatorBar;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/// The rail changes; tracked entities, colors and direction arrows do not.
@Mixin(LocatorBar.class)
abstract class LocatorGaugeMixin {
    @ModifyArg(method = "extractBackground", index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private Identifier veilmatics$base(Identifier original) {
        return WorkshopFinish.contextual(original);
    }
}
