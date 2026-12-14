package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopPicking;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class PickMixin {
    @Inject(method = "pick", at = @At("RETURN"))
    private void veilmatics$pick(float partialTicks, CallbackInfo ci) {
        WorkshopPicking.update((Minecraft) (Object) this);
    }
}
