package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.tki_sor.veilmatics.client.WorkshopCutaway;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/// Sodium builds terrain from its own worker-local LevelSlice, not RenderSectionRegion.
/// Narrow just its lookup window. No world writes, cloned palettes or per-block hooks.
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.LevelSlice", remap = false)
abstract class SodiumCutawayMixin {
    @Unique private BoundingBox veilmatics$lightVolume;

    // Take a fresh, consistent plane at the beginning of each mesh. Do not narrow
    // ChunkRenderContext itself: its full bounds govern unpacking the neighbour halo.
    @ModifyExpressionValue(method = "copyData", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/caffeinemc/mods/sodium/client/world/cloned/ChunkRenderContext;getVolume()Lnet/minecraft/world/level/levelgen/structure/BoundingBox;"))
    private BoundingBox veilmatics$meshVolume(BoundingBox source) {
        veilmatics$lightVolume = source;
        return WorkshopCutaway.visibleVolume(source, WorkshopCutaway.ceiling());
    }

    // The faces exposed by a cut sample light in the first hidden row. Giving
    // those queries the cropped bounds would turn a sunlit belt black.
    @ModifyExpressionValue(method = {"getBrightness", "getRawBrightness"}, require = 0, at = @At(value = "FIELD",
        target = "Lnet/caffeinemc/mods/sodium/client/world/LevelSlice;volume:Lnet/minecraft/world/level/levelgen/structure/BoundingBox;"))
    private BoundingBox veilmatics$fullLight(BoundingBox view) {
        return veilmatics$lightVolume != null ? veilmatics$lightVolume : view;
    }
}
