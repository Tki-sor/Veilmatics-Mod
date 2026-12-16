package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopFinish;
import net.minecraft.client.gui.components.toasts.TutorialToast;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/// Optional control hints may still use the native tutorial-shaped panel.
/// Styling one never starts a tutorial or opts the player back into hints.
@Mixin(TutorialToast.class)
abstract class HintFinishMixin {
    @ModifyArg(method = "extractRenderState", index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private Identifier veilmatics$frame(Identifier sprite) {
        return sprite.getNamespace().equals("minecraft") && sprite.getPath().equals("toast/tutorial")
                ? WorkshopFinish.RECIPE : sprite;
    }

    @ModifyArg(method = "extractRenderState", index = 4, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V"))
    private int veilmatics$ink(int color) {
        return color == 0xff000000 ? 0xffc3d9d9 : color;
    }

    @ModifyArg(method = "extractRenderState", index = 4, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V"))
    private int veilmatics$progress(int color) {
        return switch (color) {
            case 0xffffffff -> 0xff395963;
            case 0xff005500 -> 0xff87d4c9;
            case 0xff550000 -> 0xffd97b57;
            default -> color;
        };
    }
}
