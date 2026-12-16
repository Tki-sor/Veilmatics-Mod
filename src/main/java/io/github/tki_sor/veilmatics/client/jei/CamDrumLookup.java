package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.CamDrumScreen;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.simulation.CamScore;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.handlers.IGuiClickableArea;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.recipe.IFocusFactory;
import mezz.jei.api.runtime.IClickableIngredient;
import mezz.jei.api.runtime.IRecipesGui;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;

/// Clicking the drum name tests the current drawing with both clocks. The adjacent
/// spring clip is intentionally outside this rectangle. R/U still refer to the item.
final class CamDrumLookup implements IGuiContainerHandler<CamDrumScreen> {
    private static final int X = 9, Y = 4, WIDTH = 103, HEIGHT = 15;

    @Override public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(
            IClickableIngredientFactory factory, CamDrumScreen screen, double x, double y) {
        int left = screen.getLeftPos() + X, top = screen.getTopPos() + Y;
        if (x < left || y < top || x >= left + WIDTH || y >= top + HEIGHT) return Optional.empty();
        return factory.createBuilder(new ItemStack(ContentRegistry.CAM_DRUM_ITEM.get()))
                .buildWithArea(left, top, WIDTH, HEIGHT);
    }

    @Override public Collection<IGuiClickableArea> getGuiClickableAreas(
            CamDrumScreen screen, double x, double y) {
        if (x < X || x >= X + WIDTH || y < Y || y >= Y + HEIGHT || screen.getMenu().revision() < 0)
            return List.of();
        return List.of(new Bench(screen.draft()));
    }

    private record Bench(CamScore draft) implements IGuiClickableArea {
        @Override public Rect2i getArea() { return new Rect2i(X, Y, WIDTH, HEIGHT); }
        @Override public void getTooltip(ITooltipBuilder tip) {
            tip.add(MachineRecipe.text("interlock.try", draft.span()));
        }

        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            ProcessJournal.fromDrum(draft, () -> {
                if (!MachineBook.program(Machine.INTERLOCK, List.of("counted_parts", "metered_water"), false)) return;
                // The first visible bench also works if history integration is disabled.
                for (var layout : gui.getVisibleRecipeLayouts())
                    if (MachineRecipeCategory.plate(layout) instanceof InterlockPlate bench) bench.seed(draft);
            });
        }
    }
}
