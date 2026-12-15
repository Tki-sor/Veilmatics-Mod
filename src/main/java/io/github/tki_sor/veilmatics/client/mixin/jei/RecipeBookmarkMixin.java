package io.github.tki_sor.veilmatics.client.mixin.jei;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.tki_sor.veilmatics.client.jei.MachineBook;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.RecipeIngredientRole;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "mezz.jei.gui.bookmarks.RecipeBookmark", remap = false)
abstract class RecipeBookmarkMixin {
    /// A layout-only trial has neither a product nor a consumed input. If the normal
    /// JEI fallbacks both fail, use a retained fitting as the bookmark's cover.
    @WrapOperation(method = "create", require = 0, at = @At(value = "INVOKE", ordinal = 1,
            target = "Lmezz/jei/gui/bookmarks/RecipeBookmark;findFirst(Lmezz/jei/api/gui/ingredient/IRecipeSlotsView;Lmezz/jei/api/recipe/RecipeIngredientRole;)Lmezz/jei/api/ingredients/ITypedIngredient;"))
    private static @Nullable ITypedIngredient<?> veilmatics$cover(IRecipeSlotsView slots, RecipeIngredientRole role,
            Operation<ITypedIngredient<?>> find, @Local(argsOnly = true) IRecipeLayoutDrawable<?> layout) {
        var original = find.call(slots, role);
        if (original != null || !MachineBook.isDrawing(layout)) return original;
        return find.call(slots, RecipeIngredientRole.CRAFTING_STATION);
    }
}
