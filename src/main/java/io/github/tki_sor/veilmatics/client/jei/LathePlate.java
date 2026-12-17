package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.GearLatheBlock.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.LatheCutaway;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.IdentityHashMap;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/// The bed is the control. Pull across the empty saddles to compare a single
/// plate with a four-plate cut; drag the ruler below to inspect a tooth.
final class LathePlate extends ProcessPlate {
    private static final Component MOUNT = hint("indexing_head.link");
    private static final Component BATCH = hint("gear_lathe.batch");
    private final IdentityHashMap<IRecipeSlotDrawable, Integer> shown = new IdentityHashMap<>();
    private int width;
    private Component energy = Component.empty(), watts = Component.empty(), rate = Component.empty();
    private Component load = Component.empty();

    static final class Mark implements IDrawable {
        private final ItemStack gear = ContentRegistry.STEEL_GEAR.get().getDefaultInstance();
        @Override public int getWidth() { return 16; }
        @Override public int getHeight() { return 16; }
        @Override public void draw(GuiGraphicsExtractor g, int x, int y) { g.item(gear, x, y); }
    }

    private static Component hint(String part) { return Component.translatable("tooltip.veilmatics.item." + part); }

    static MachineRecipe recipe() {
        return MachineRecipes.card(Machine.GEARWORK, "steel", "lathe.gears",
                List.of(stack(Port.REAR, ContentRegistry.STEEL_PLATE.get(), 1)),
                List.of(stack(Port.BOTTOM, ContentRegistry.GEAR_LATHE_ITEM.get(), 1),
                        stack(Port.RIGHT, ContentRegistry.INDEXING_HEAD_ITEM.get(), 1)),
                List.of(stack(Port.FRONT, ContentRegistry.STEEL_GEAR.get(), PAIR)),
                new ProcessStats(ProcessStats.Power.GRID_IN, WORK_J, CYCLE, 0), hint("gear_lathe.cut"), BATCH);
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe r, long bucket) {
        ProcessIndicators.stack(b, INPUT, r.inputs().getFirst(), 12, 48).setSlotName("lathe.feed");
        ProcessIndicators.stack(b, OUTPUT, r.outputs().getFirst(), 176, 48).setSlotName("lathe.product");
        ProcessIndicators.stack(b, CRAFTING_STATION, r.kept().getFirst(), 12, 95, BATCH);
        ProcessIndicators.stack(b, CRAFTING_STATION, r.kept().getLast(), 176, 95, text("lathe.option"), MOUNT)
                .setSlotName("lathe.head");
    }

    LathePlate(MachineRecipe recipe) {
        super(recipe, null, new Track(42, 86, 120), CYCLE);
    }

    void inspect(int n) {
        preview().settingAt(0, Math.clamp(n, 1, 4));
        sync();
    }

    private void sync() {
        int n = Math.clamp(preview().setting(0, 1), 1, 4);
        if (n == width) return;
        width = n;
        energy = Component.literal(EngineeringUnits.energy(n * WORK_J));
        watts = Component.literal(EngineeringUnits.power(n * WORK_J * (20.0 / CYCLE)));
        rate = Component.literal(ProcessStats.Rate.at(CYCLE, 100).items(n * PAIR));
        load = text("lathe.width", n);
    }

    @Override boolean regulator(double x, double y) { return inside(x, y, 38, 34, 128, 42); }
    @Override void adjust(double x, double y) { inspect(1 + (int)(x - 38) / 32); }
    @Override boolean adjustable(IRecipeSlotDrawable slot) {
        return slot.getSlotName().orElse("").startsWith("lathe.");
    }
    @Override void displayOrder(IRecipeSlotDrawable slot) {
        sync();
        if (Integer.valueOf(width).equals(shown.put(slot, width))) return;
        slot.clearDisplayOverrides();
        var display = slot.createDisplayOverrides();
        switch (slot.getSlotName().orElse("")) {
            case "lathe.feed" -> display.add(new ItemStack(ContentRegistry.STEEL_PLATE.get(), width));
            case "lathe.product" -> display.add(new ItemStack(ContentRegistry.STEEL_GEAR.get(), width * PAIR));
            case "lathe.head" -> display.add(new ItemStack(ContentRegistry.INDEXING_HEAD_ITEM.get(), Math.max(1, width - 1)));
        }
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe r) {
        LatheCutaway.frame(g);
        CrusherGauge.socket(g, 12, 48, SILVER);
        CrusherGauge.socket(g, 176, 48, MINT);
        CrusherGauge.socket(g, 12, 95, GOLD);
        CrusherGauge.socket(g, 176, 95, GOLD);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        sync();
        LatheCutaway.bed(g, frame.phase(), width, width, false, true);
        ProcessArt.text(g, rates().duration(), 30, 22, 51, PAPER);
        ProcessArt.text(g, load, 102, 22, 79, GOLD);
        ProcessArt.text(g, rate, 171, 22, 60, MINT);
        ProcessArt.text(g, watts, 65, 98, 60, GOLD);
        ProcessArt.text(g, energy, 132, 98, 56, SILVER);
        if (width == 1) {
            g.fill(172, 94, 179, 95, MINT);
            g.fill(175, 91, 176, 98, MINT);
        }
    }

    @Override Component stage(double t) { return text(t < .1 ? "lathe.load" : t < .86 ? "lathe.cut" : "lathe.lift"); }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (regulator(x, y)) {
            tip.add(text("lathe.drag"));
            tip.add(BATCH);
        } else if (inside(x, y, 34, 94, 130, 24)) tip.add(hint("gear_lathe.cut"));
    }
}
