package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.FlowChartScreen;
import io.github.tki_sor.veilmatics.client.SpliceScreen;
import io.github.tki_sor.veilmatics.client.TraceScreen;
import io.github.tki_sor.veilmatics.simulation.FlowChart;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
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
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/// Follow just this cut into the desk. A tray with another roll or a normal
/// lookup for the recorder starts its own trial, with no global selection.
final class TraceLookup implements IGuiContainerHandler<TraceScreen> {
    private static final int X = 9, Y = 4, WIDTH = 86, HEIGHT = 15;
    private static final Identifier PAGE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "interlock/trace");

    @Override public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(
            IClickableIngredientFactory factory, TraceScreen screen, double x, double y) {
        int left = screen.getLeftPos() + X, top = screen.getTopPos() + Y;
        if (x < left || y < top || x >= left + WIDTH || y >= top + HEIGHT) return Optional.empty();
        var roll = new ItemStack(ContentRegistry.TRACE_ROLL.get());
        roll.set(ContentRegistry.CONTACT_CHART.get(), screen.getMenu().sheet());
        return factory.createBuilder(roll).buildWithArea(left, top, WIDTH, HEIGHT);
    }

    @Override public Collection<IGuiClickableArea> getGuiClickableAreas(TraceScreen screen, double x, double y) {
        if (x < X || x >= X + WIDTH || y < Y || y >= Y + HEIGHT) return List.of();
        var sheet = screen.getMenu().sheet();
        if (sheet.blank()) return List.of();
        return List.of(new Cue(sheet, screen.point(), screen.markTime()));
    }

    /// Preview an unprinted cut only as a diagram, never as an inventory
    /// ingredient or an externally draggable stack.
    static final class Press implements IGuiContainerHandler<SpliceScreen> {
        @Override public Collection<IGuiClickableArea> getGuiClickableAreas(SpliceScreen screen, double x, double y) {
            if (x < X || x >= X + WIDTH || y < Y || y >= Y + HEIGHT) return List.of();
            var roll = screen.trial();
            if (roll.blank()) return List.of();
            int pointer = screen.trialTime();
            return List.of(new Cue(roll, roll.indexAt(pointer), pointer, true));
        }
    }

    /// A hydraulic recording isn't a redstone roll until somebody pays for
    /// an impression. The label opens a local rehearsal only, never a stack.
    static final class Reeds implements IGuiContainerHandler<FlowChartScreen> {
        @Override public Collection<IGuiClickableArea> getGuiClickableAreas(FlowChartScreen screen, double x, double y) {
            if (x < X || x >= X + WIDTH || y < Y || y >= Y + HEIGHT) return List.of();
            var roll = screen.trial();
            if (roll.blank()) return List.of(new Scale(screen.getMenu().sheet(),screen.selectedPort(),screen.point()));
            int cursor = screen.trialTime();
            return List.of(new Cue(roll, roll.indexAt(cursor), cursor, true));
        }
    }

    record Scale(FlowChart sheet, int face, int tooth) implements IGuiClickableArea {
        @Override public Rect2i getArea() { return new Rect2i(X,Y,WIDTH,HEIGHT); }
        @Override public void getTooltip(ITooltipBuilder tip) { tip.add(MachineRecipe.text("weigh.title_hint")); }
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            MachineBook.open(MachineRecipe.Machine.INTERLOCK.recipeId("distributor"), page -> {
                if (page instanceof YokePlate yoke) yoke.load(sheet,face,tooth);
            });
        }
    }

    record Cue(TraceRoll sheet, int point, int tick, boolean trial) implements IGuiClickableArea {
        Cue(TraceRoll sheet, int point, int tick) { this(sheet, point, tick, false); }
        @Override public Rect2i getArea() { return new Rect2i(X, Y, WIDTH, HEIGHT); }
        @Override public void getTooltip(ITooltipBuilder tip) {
            tip.add(MachineRecipe.text(trial && sheet.end() == TraceRoll.End.HYDRAULIC
                    ? "trace.flow_try" : trial ? "echo.study" : "trace.try"));
        }

        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            ProcessJournal.fromChart(this, () -> MachineBook.open(PAGE, page -> {
                if (page instanceof TracePlate bench) bench.cue(this);
            }));
        }
    }
}
