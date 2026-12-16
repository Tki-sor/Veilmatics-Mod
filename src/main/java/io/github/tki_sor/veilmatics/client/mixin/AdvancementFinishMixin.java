package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopFinish;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/// Keep the challenge distinction, advancement icon and the native crossfade
/// between a multiline title and its description. Only replace default RGB.
@Mixin(AdvancementToast.class)
abstract class AdvancementFinishMixin {
    @ModifyArg(method = "extractRenderState", index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private Identifier veilmatics$frame(Identifier sprite) {
        return sprite.getNamespace().equals("minecraft") && sprite.getPath().equals("toast/advancement")
                ? WorkshopFinish.RECIPE : sprite;
    }

    @ModifyArg(method = "extractRenderState", index = 4, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)V"))
    private int veilmatics$title(int color) {
        int alpha = color & 0xff000000;
        return switch (color & 0xffffff) {
            case 0xffff00 -> alpha | 0xffc487;
            case 0xff88ff -> alpha | 0x96e7dd;
            default -> color;
        };
    }

    @ModifyArg(method = "extractRenderState", index = 4, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V"))
    private int veilmatics$ink(int color) {
        return (color & 0xffffff) == 0xffffff ? (color & 0xff000000) | 0xc3d9d9 : color;
    }
}
