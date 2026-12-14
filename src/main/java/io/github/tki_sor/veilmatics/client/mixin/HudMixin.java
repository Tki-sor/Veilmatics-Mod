package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopHotbar;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class HudMixin {
    @Shadow protected abstract Player getCameraPlayer();
    @Shadow protected abstract void extractSlot(GuiGraphicsExtractor graphics, int x, int y,
                                               Player player, ItemStack stack, int seed);

    @Inject(method = "extractItemHotbar", at = @At("HEAD"), cancellable = true)
    private void veilmatics$hotbar(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (WorkshopHotbar.draw(graphics, getCameraPlayer(), this::extractSlot)) ci.cancel();
    }
}
