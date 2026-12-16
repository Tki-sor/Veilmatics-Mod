package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.DistrictPalette;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.world.level.ColorResolver;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/// Wrap the four built-in functions once, before the client registers
/// tint caches. Vanilla and Sodium then cache and blend the same samples.
/// No mutable world, per-frame pass, extra cache or server biome edit.
@Mixin(BiomeColors.class)
abstract class DistrictPaletteMixin {
    @Shadow @Final @Mutable public static ColorResolver GRASS_COLOR_RESOLVER;
    @Shadow @Final @Mutable public static ColorResolver FOLIAGE_COLOR_RESOLVER;
    @Shadow @Final @Mutable public static ColorResolver DRY_FOLIAGE_COLOR_RESOLVER;
    @Shadow @Final @Mutable public static ColorResolver WATER_COLOR_RESOLVER;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void veilmatics$gradeLandscape(CallbackInfo ci) {
        var grass = GRASS_COLOR_RESOLVER;
        var foliage = FOLIAGE_COLOR_RESOLVER;
        var dry = DRY_FOLIAGE_COLOR_RESOLVER;
        var water = WATER_COLOR_RESOLVER;
        GRASS_COLOR_RESOLVER = (biome, x, z) -> DistrictPalette.canopy(grass.getColor(biome, x, z));
        FOLIAGE_COLOR_RESOLVER = (biome, x, z) -> DistrictPalette.canopy(foliage.getColor(biome, x, z));
        DRY_FOLIAGE_COLOR_RESOLVER = (biome, x, z) -> DistrictPalette.canopy(dry.getColor(biome, x, z));
        WATER_COLOR_RESOLVER = (biome, x, z) -> DistrictPalette.river(water.getColor(biome, x, z));
    }
}
