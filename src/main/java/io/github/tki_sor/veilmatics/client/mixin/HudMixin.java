package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopFinish;
import io.github.tki_sor.veilmatics.client.WorkshopHotbar;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class HudMixin {
    @Shadow protected abstract Player getCameraPlayer();
    @Shadow protected abstract void extractSlot(GuiGraphicsExtractor graphics, int x, int y,
                                               Player player, ItemStack stack, int seed);

    // Vanilla still renders the first-person bar, both hand choices and the
    // partial attack indicator. Only swap its own six sprite identifiers.
    @ModifyArg(method = "extractItemHotbar", index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private Identifier veilmatics$slotFrame(Identifier original) {
        return WorkshopFinish.hotbar(original);
    }

    @ModifyArg(method = "extractItemHotbar", index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIIIIIII)V"))
    private Identifier veilmatics$chargeFrame(Identifier original) {
        return WorkshopFinish.hotbar(original);
    }

    @Inject(method = "extractItemHotbar", at = @At("HEAD"), cancellable = true)
    private void veilmatics$hotbar(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (WorkshopHotbar.draw(graphics, getCameraPlayer(), this::extractSlot)) ci.cancel();
    }
}
