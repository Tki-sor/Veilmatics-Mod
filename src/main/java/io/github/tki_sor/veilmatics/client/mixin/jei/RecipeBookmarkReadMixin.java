package io.github.tki_sor.veilmatics.client.mixin.jei;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.tki_sor.veilmatics.client.jei.MachineBook;
import java.util.List;
import mezz.jei.api.ingredients.IIngredientSupplier;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "mezz.jei.gui.bookmarks.BookmarkCodec", remap = false)
abstract class RecipeBookmarkReadMixin {
    /// This JEI release decodes both history and bookmarks without building a
    /// layout or calling RecipeBookmark.create. Match our live cover fallback
    /// at its last chance to choose an icon, never in the ingredient index.
    @WrapOperation(method = "lambda$createRecipeBookmarkCodec$2", require = 0,
            at = @At(value = "INVOKE", ordinal = 1,
                    target = "Lmezz/jei/api/ingredients/IIngredientSupplier;getIngredients(Lmezz/jei/api/recipe/RecipeIngredientRole;)Ljava/util/List;"))
    private static List<ITypedIngredient<?>> veilmatics$restoreCover(IIngredientSupplier ingredients,
            RecipeIngredientRole role, Operation<List<ITypedIngredient<?>>> find,
            @Local(argsOnly = true) IRecipeCategory<?> category) {
        var inputs = find.call(ingredients, role);
        if (role != RecipeIngredientRole.INPUT || !inputs.isEmpty() || !MachineBook.isDrawing(category)) return inputs;
        return find.call(ingredients, RecipeIngredientRole.CRAFTING_STATION);
    }
}
