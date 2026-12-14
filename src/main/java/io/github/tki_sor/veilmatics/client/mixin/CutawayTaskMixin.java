package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopCutaway;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.client.renderer.chunk.SectionRenderDispatcher$RenderSection$CompileTask")
abstract class CutawayTaskMixin {
    @Shadow @Final private RenderSectionRegion region;

    // Even a cancelled task can publish an empty mesh after a newer layer was selected.
    @Inject(method = "doTask", at = @At("RETURN"))
    private void veilmatics$checkSnapshot(CallbackInfoReturnable<?> result) {
        ((WorkshopCutaway.Snapshot) region).veilmatics$checkCutaway();
    }
}
