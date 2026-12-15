package io.github.tki_sor.veilmatics.client.mixin.jei;

import io.github.tki_sor.veilmatics.client.WorkshopSurface;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "mezz.jei.gui.recipes.RecipesGui", remap = false)
abstract class RecipeSurfaceMixin implements WorkshopSurface {}
