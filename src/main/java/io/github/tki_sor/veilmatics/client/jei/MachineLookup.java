package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.MachinePortsScreen;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.RockCondenserBlock;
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
            return List.of(new Reservoir(screen.getMenu().floorBuckets()));
        if (!actual.isEmpty()) {
            for (var machine : Machine.values()) {
                if (actual.is(machine.blockItem().asItem())) return List.of(new Sheet(machine, screen.getMenu()));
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

    private record Reservoir(int floor) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            MachineBook.open(Machine.PUMPING.recipeId("surge_buffer"), page -> {
                if (page instanceof SurgePlate tank) tank.selectReserve(floor);
            });
        }
    }

    private record Sheet(Machine machine, MachinePortsMenu menu) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            if (machine == Machine.ASSEMBLY || machine == Machine.ELECTROLYSIS) {
                var workshop = machine == Machine.ASSEMBLY
                        ? ContentRegistry.ARCANE_ASSEMBLER.get() : ContentRegistry.ELECTROLYSIS_CELL.get();
                var family = workshop.recipeFamily(menu.recipe());
                if (family != null && MachineBook.program(machine, family, menu.accelerated())) return;
            } else if (machine == Machine.PRESS) {
                int program = menu.programCode();
                // The die only identifies the next billet, not a guessed input
                // for an unfinished stroke. Unknown inputs open the whole book.
                String billet = switch ((program >>> 5) & 7) {
                    case 1 -> "iron_ingot";
                    case 2 -> "hot_iron_ingot";
                    case 3 -> "hot_raw_iron";
                    case 4 -> "cold_nuggets";
                    default -> null;
                };
                if (billet != null && MachineBook.open(machine.recipeId(billet),
                        page -> page.selectUpgrade((program & 16) != 0))) return;
            } else if (machine == Machine.CONDENSING) {
                int inside = menu.programCode() & (RockCondenserBlock.WATER_INSIDE | RockCondenserBlock.LAVA_INSIDE);
                if (MachineBook.open(machine.recipeId("cobblestone"), page -> page.selectSupplies(inside))) return;
            } else if (machine == Machine.STEAM_POWER && menu.mode() == ProcessBuffer.RUNNING) {
                boolean condense = menu.recipe() == 1;
                if (MachineBook.open(machine.recipeId("boil_bucket"), page -> page.selectUpgrade(condense))) return;
            } else if (machine == Machine.ALLOYING && menu.pipedQuench()
                    && MachineBook.open(machine.recipeId("water_quench"))) return;
            gui.showTypes(List.of(machine.type));
        }
    }
}
