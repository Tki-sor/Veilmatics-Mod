package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopMotion;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Options.class)
abstract class MotionOptionsMixin {
    /// Use the vanilla options.txt visitor both ways. No separate file or world data.
    @Inject(method = "processOptions", at = @At("TAIL"))
    private void veilmatics$motion(Options.FieldAccess fields, CallbackInfo ci) {
        fields.process("veilmaticsReduceMotion", WorkshopMotion.REDUCE);
        fields.process("veilmaticsResearchTips", io.github.tki_sor.veilmatics.client.PlantRoute.GUIDANCE);
    }
}
