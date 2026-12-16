package io.github.tki_sor.veilmatics.client.mixin.jei;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.tki_sor.veilmatics.client.WorkshopSurface;
import io.github.tki_sor.veilmatics.client.jei.MachineBook;
import io.github.tki_sor.veilmatics.client.jei.ProcessDesk;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IRecipesGui;
import mezz.jei.common.util.ImmutableRect2i;
import mezz.jei.gui.elements.IconButton;
import mezz.jei.gui.recipes.RecipeGuiGrid;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

@Pseudo
@Mixin(targets = "mezz.jei.gui.recipes.RecipesGui", remap = false)
abstract class RecipeSurfaceMixin implements WorkshopSurface {
    /// Let JEI calculate how many diagrams fit first. Keep that row count even on
    /// the last page and leave scrolling alone. Compact only unused space, before
    /// JEI positions its slots, tool buttons, station tab and mouse regions.
    @ModifyExpressionValue(method = "updateLayout", require = 0, at = @At(value = "INVOKE",
            target = "Lmezz/jei/gui/recipes/RecipesGui;calculateAreaToFitLayouts(Lmezz/jei/common/util/ImmutableRect2i;II)Lmezz/jei/common/util/ImmutableRect2i;"))
    private ImmutableRect2i veilmatics$fit(ImmutableRect2i area, @Local IRecipeCategory<?> category,
            @Local RecipeGuiGrid grid, @Local(ordinal = 1) ImmutableRect2i viewport, @Local int scrollSpace) {
        if (scrollSpace != 0 || !MachineBook.isDrawing(category) || grid.rows() < 1) return area;
        int minimum = grid.rows() * (category.getHeight() + 4) + 4;
        int slack = viewport.height() - minimum;
        return slack > 0 && slack < area.height() ? area.cropBottom(slack) : area;
    }

    @WrapWithCondition(method = "extractBackground", require = 0, at = @At(value = "INVOKE",
            target = "Lmezz/jei/common/gui/elements/ScalableDrawable;draw(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lmezz/jei/common/util/ImmutableRect2i;)V"))
    private boolean veilmatics$desk(@Coerce Object background, GuiGraphicsExtractor g, ImmutableRect2i area) {
        var desk = ProcessDesk.current();
        if (desk == null) return true;
        desk.housing(g, area);
        return false;
    }

    @WrapWithCondition(method = "extractRenderState", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V"))
    private boolean veilmatics$noGreyBars(GuiGraphicsExtractor g, int x, int y, int r, int b, int ink) {
        return ProcessDesk.current() == null;
    }

    @WrapWithCondition(method = "extractRenderState", require = 0, at = @At(value = "INVOKE",
            target = "Lmezz/jei/common/util/StringUtil;drawCenteredStringWithShadow(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;Ljava/lang/String;Lmezz/jei/common/util/ImmutableRect2i;I)V"))
    private boolean veilmatics$number(GuiGraphicsExtractor g, Font font, String text, ImmutableRect2i area, int ink) {
        var desk = ProcessDesk.current();
        if (desk == null) return true;
        var view = (IRecipesGui) (Object) this;
        int pages = view.getPageCount();
        if (pages < 2) return false;
        desk.index(g,area,font.width(text),view.getPageIndex(),pages);
        return true;
    }

    @WrapWithCondition(method = "extractRenderState", require = 0, at = @At(value = "INVOKE",
            target = "Lmezz/jei/gui/elements/IconButton;draw(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"))
    private boolean veilmatics$skipIdleArrows(IconButton arrow, GuiGraphicsExtractor g) {
        return ProcessDesk.current() == null || arrow.isActive();
    }
}
