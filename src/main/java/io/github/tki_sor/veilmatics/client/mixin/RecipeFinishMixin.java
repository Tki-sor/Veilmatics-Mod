package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopFinish;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/// Keep the vanilla recipe book's queue, sound, accessibility time, text and
/// cycling output icons. No other toast type or third-party warning is affected.
@Mixin(RecipeToast.class)
abstract class RecipeFinishMixin {
    @ModifyArg(method = "extractRenderState", index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private Identifier veilmatics$frame(Identifier original) {
        return WorkshopFinish.RECIPE;
    }

    @ModifyArg(method = "extractRenderState", index = 4, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)V"))
    private int veilmatics$ink(int color) {
        return switch (color) {
            case 0xff500050 -> 0xffffc487;
            case 0xff000000 -> 0xffc3d9d9;
            default -> color;
        };
    }
}
