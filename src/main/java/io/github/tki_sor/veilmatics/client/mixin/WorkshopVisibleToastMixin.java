package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopSurface;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.TutorialToast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.gui.components.toasts.ToastManager$ToastInstance")
abstract class WorkshopVisibleToastMixin {
    @Shadow public abstract Toast getToast();

    /// An already visible unlock keeps its normal lifetime while the drawing is out of sight.
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void veilmatics$clearWorkbench(CallbackInfo ci) {
        if (Minecraft.getInstance().gui.screen() instanceof WorkshopSurface
                && (getToast() instanceof RecipeToast || getToast() instanceof AdvancementToast
                || getToast() instanceof TutorialToast)) ci.cancel();
    }
}
