package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.MachinePortsScreen;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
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

/// A machine's name is a link to its process, not an extra button in the port editor.
/// Its actual item remains available to normal Recipe, Uses and Bookmark bindings.
final class MachineLookup implements IGuiContainerHandler<MachinePortsScreen> {
    private static final int X = 6, Y = 4, WIDTH = 115, HEIGHT = 16;

    @Override public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(
            IClickableIngredientFactory factory, MachinePortsScreen screen, double x, double y) {
        var item = screen.getMenu().displayItem();
        int left = screen.getLeftPos() + X, top = screen.getTopPos() + Y;
        if (item.isEmpty() || x < left || y < top || x >= left + WIDTH || y >= top + HEIGHT) return Optional.empty();
        return factory.createBuilder(item).buildWithArea(left, top, WIDTH, HEIGHT);
    }

    @Override public Collection<IGuiClickableArea> getGuiClickableAreas(
            MachinePortsScreen screen, double mouseX, double mouseY) {
        if (mouseX < X || mouseY < Y || mouseX >= X + WIDTH || mouseY >= Y + HEIGHT) return List.of();
        ItemStack actual = screen.getMenu().displayItem();
        if (actual.is(ContentRegistry.SURGE_TANK_ITEM.get()))
            return List.of(new Reservoir());
        if (!actual.isEmpty()) {
            for (var machine : Machine.values()) {
                if (actual.is(machine.blockItem().asItem())) return List.of(new Sheet(machine));
            }
        }
        return List.of();
    }

    private interface Heading extends IGuiClickableArea {
        @Override default Rect2i getArea() { return new Rect2i(X, Y, WIDTH, HEIGHT); }
        @Override default void getTooltip(ITooltipBuilder tip) {
            tip.add(MachineRecipe.text("desk.read"));
        }

    }

    private record Reservoir() implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            MachineBook.open(Machine.PUMPING.recipeId("surge_buffer"));
        }
    }

    private record Sheet(Machine machine) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            gui.showTypes(List.of(machine.type));
        }
    }
}
