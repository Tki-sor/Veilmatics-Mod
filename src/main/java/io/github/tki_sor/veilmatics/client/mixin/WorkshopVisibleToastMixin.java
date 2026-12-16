package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopNotices;
import io.github.tki_sor.veilmatics.client.WorkshopSurface;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.Toast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.gui.components.toasts.ToastManager$ToastInstance")
abstract class WorkshopVisibleToastMixin implements WorkshopNotices.Slot {
    @Shadow public abstract Toast getToast();

    /// All normal slots move together. Keep the native X animation intact.
    @ModifyArg(method = "extractRenderState", index = 1, at = @At(value = "INVOKE",
            target = "Lorg/joml/Matrix3x2fStack;translate(FF)Lorg/joml/Matrix3x2f;"))
    private float veilmatics$lane(float y) {
        return y + WorkshopNotices.offset(getToast());
    }

    /// An already visible unlock keeps its normal lifetime while the drawing is out of sight.
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void veilmatics$clearWorkbench(CallbackInfo ci) {
        if (Minecraft.getInstance().gui.screen() instanceof WorkshopSurface
                && WorkshopNotices.ordinary(getToast())) ci.cancel();
    }
}
