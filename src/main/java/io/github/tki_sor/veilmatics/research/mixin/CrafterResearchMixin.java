package io.github.tki_sor.veilmatics.research.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.tki_sor.veilmatics.server.Manufacturing;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.block.CrafterBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/// Filter after the crafter's recipe cache, before the dispensing or payment
/// path. The next pulse can succeed immediately after a shared unlock.
@Mixin(CrafterBlock.class)
abstract class CrafterResearchMixin {
    @ModifyReturnValue(method = "getPotentialResults", at = @At("RETURN"))
    private static Optional<RecipeHolder<CraftingRecipe>> veilmatics$automatic(
            Optional<RecipeHolder<CraftingRecipe>> match, ServerLevel level, CraftingInput input) {
        if (match.isEmpty()) return match;
        var recipe = match.get().value();
        // Only vanilla fixed-output recipes. Never run another mod's custom
        // assembly or random item transformations an extra time for a preview.
        if (recipe.getClass() != ShapedRecipe.class && recipe.getClass() != ShapelessRecipe.class) return match;
        return Manufacturing.missing(level, recipe.assemble(input).getItem()) == null ? match : Optional.empty();
    }
}
