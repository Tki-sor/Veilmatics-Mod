package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.CastingCutaway;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.ContinuousCasterBlock;
import io.github.tki_sor.veilmatics.simulation.CastingRun;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.CastingRun.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

/// Size the actual mold bank by dragging over the copper feed rail. A separate
/// heat key compares the cold route with a live blast-furnace hand-off.
final class CastingPlate extends ProcessPlate {
    private static final String TANK = "veilmatics.cast.jacket";
    private static final Component ROLLS = hint("chill_roll.link");
    private static final Component CARBON = hint("carbon_head.fuel");
    private static final Component DIRECT = hint("continuous_caster.hot");
    private final IdentityHashMap<IRecipeSlotDrawable, Integer> shown = new IdentityHashMap<>();
    private final int metal;
    private int width;
    private int hot;
    private Component energy = Component.empty(), watts = Component.empty(), rate = Component.empty();
    private Component volume = Component.empty(), heat = Component.empty();

    static final class Mark implements IDrawable {
        private final ItemStack body = ContentRegistry.CONTINUOUS_CASTER_ITEM.get().getDefaultInstance();
        @Override public int getWidth() { return 16; }
        @Override public int getHeight() { return 16; }
        @Override public void draw(GuiGraphicsExtractor g, int x, int y) { g.item(body, x, y); }
    }

    private static Component hint(String key) { return Component.translatable("tooltip.veilmatics.item." + key); }

    static String page(int metal) {
        return switch (metal) {
            case STEEL -> "steel";
            case COPPER -> "copper";
            default -> "iron";
        };
    }

    static List<MachineRecipe> recipes() {
        return List.of(recipe(IRON), recipe(COPPER), recipe(STEEL));
    }

    private static MachineRecipe recipe(int metal) {
        int width = metal == STEEL ? 4 : 1;
        var run = new CastingRun(metal, width, 0, 0);
        var ingot = stack(Port.REAR, metal == COPPER ? Items.COPPER_INGOT : Items.IRON_INGOT, width);
        var core = stack(Port.BOTTOM, ContentRegistry.CONTINUOUS_CASTER_ITEM.get(), 1);
        var roll = stack(Port.LEFT, ContentRegistry.CHILL_ROLL_ITEM.get(), Math.max(1, width - 1));
        var trough = new MachineRecipe.Stack(Port.REAR, List.of(ContentRegistry.CASTING_TROUGH_ITEM.get(),
                ContentRegistry.CASTING_DIVERTER_ITEM.get()), 1);
        var fuel = new MachineRecipe.Stack(Port.RIGHT, List.of(Items.COAL, Items.CHARCOAL), 1);
        return MachineRecipes.card(Machine.CASTING, page(metal), "cast." + page(metal),
                metal == STEEL ? List.of(ingot, fuel) : List.of(ingot),
                metal == STEEL ? List.of(core, roll, stack(Port.TOP, ContentRegistry.CARBON_HEAD_ITEM.get(), 1), trough)
                        : List.of(core, roll, trough),
                List.of(stack(Port.FRONT, ContinuousCasterBlock.plate(metal), width)),
                new ProcessStats(ProcessStats.Power.GRID_IN, run.joules(), run.ticks(), 0),
                List.of(MachineRecipes.waterInput(run.water())), DIRECT, metal == STEEL ? CARBON : ROLLS);
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        ProcessIndicators.stack(b, INPUT, recipe.inputs().getFirst(), 10, 35).setSlotName("cast.ingot");
        ProcessLayout.liquid(b, recipe.liquids().getFirst(), bucket, "cast.jacket", 35, 34, 16, 48);
        ProcessIndicators.stack(b, OUTPUT, recipe.outputs().getFirst(), 176, 48).setSlotName("cast.sheet");
        ProcessIndicators.retained(b, recipe.kept().getFirst(), 10, 96, DIRECT);
        ProcessIndicators.stack(b, CRAFTING_STATION, recipe.kept().getLast(), 176, 72,
                text("cast.optional"), hint("casting_trough.pour"), hint("casting_diverter.purpose"));
        ProcessIndicators.stack(b, CRAFTING_STATION, recipe.kept().get(1), 176, 96,
                text("cast.optional"), ROLLS).setSlotName("cast.roll");
        if (recipe.inputs().size() > 1) {
            ProcessIndicators.stack(b, INPUT, recipe.inputs().get(1), 10, 66, CARBON);
            ProcessIndicators.retained(b, recipe.kept().get(2), 35, 96, hint("carbon_head.purpose"));
        }
    }

    CastingPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(58, 86, 104));
        metal = recipe.inputs().size() > 1 ? STEEL : recipe.inputs().getFirst().alternatives().getFirst().asItem()
                == Items.COPPER_INGOT ? COPPER : IRON;
    }

    void inspect(int size, int warm) {
        preview().settingAt(0, Math.clamp(size, 1, LANES));
        preview().settingAt(1, Math.clamp(warm, 0, size));
        sync();
    }

    private void sync() {
        int n = Math.clamp(preview().setting(0, metal == STEEL ? 4 : 1), 1, LANES);
        int warm = Math.clamp(preview().setting(1, 0), 0, n);
        if (n == width && hot == warm) return;
        width = n;
        hot = warm;
        var run = new CastingRun(metal, n, hot, 0);
        energy = Component.literal(EngineeringUnits.energy(run.joules()));
        watts = Component.literal(EngineeringUnits.power(run.watts()));
        rate = Component.literal(ProcessStats.Rate.at(run.ticks(), 100).items(n));
        volume = Component.literal(EngineeringUnits.volume(run.water()));
        heat = text(hot == 0 ? "cast.cold" : hot == width ? "cast.hot" : "cast.mixed", hot);
    }

    @Override int keyAt(double x, double y) { return inside(x, y, 56, 20, 49, 12) ? 0 : -1; }
    @Override void pressKey(int key) { sync(); inspect(width, hot == 0 ? width : 0); }
    @Override boolean regulator(double x, double y) { return inside(x, y, 57, 34, 107, 46); }
    @Override void adjust(double x, double y) {
        sync();
        int n = Math.clamp(1 + (int)(x - 58) / 26, 1, LANES);
        inspect(n, hot == width ? n : Math.min(hot, n));
    }
    @Override boolean adjustable(IRecipeSlotDrawable slot) {
        var name = slot.getSlotName().orElse("");
        return name.startsWith("cast.") || name.equals(TANK);
    }

    @Override void displayOrder(IRecipeSlotDrawable slot) {
        sync();
        if (Integer.valueOf(width).equals(shown.put(slot, width))) return;
        slot.clearDisplayOverrides();
        var display = slot.createDisplayOverrides();
        switch (slot.getSlotName().orElse("")) {
            case "cast.ingot" -> display.add(new ItemStack(metal == COPPER ? Items.COPPER_INGOT : Items.IRON_INGOT, width));
            case "cast.sheet" -> display.add(new ItemStack(ContinuousCasterBlock.plate(metal), width));
            case "cast.roll" -> display.add(new ItemStack(ContentRegistry.CHILL_ROLL_ITEM.get(), Math.max(1, width-1)));
            case TANK -> display.add(Fluids.WATER, new CastingRun(metal, width, 0, 0).water());
        }
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe r) {
        CastingCutaway.frame(g);
        g.fill(57, 84, 163, 89, INK);
        CrusherGauge.socket(g, 10, 35, SILVER);
        CrusherGauge.socket(g, 176, 48, MINT);
        CrusherGauge.socket(g, 10, 96, GOLD);
        CrusherGauge.socket(g, 176, 72, GOLD);
        CrusherGauge.socket(g, 176, 96, GOLD);
        if (r.inputs().size() > 1) {
            CrusherGauge.socket(g, 10, 66, GOLD);
            CrusherGauge.socket(g, 35, 96, GOLD);
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        sync();
        CastingCutaway.draw(g, frame.phase(), metal, width, width, hot, false, true);
        g.fill(58, 85, 58 + (int)Math.round(frame.phase() * 104), 88, MINT);
        g.fill(56, 20, 105, 32, overKey(0) ? 0xff6e4932 : 0xff203e48);
        g.fill(58, 22, 60, 30, hot == 0 ? SILVER : GOLD);
        ProcessArt.text(g, volume, 28, 22, 51, 0xff88cee6);
        ProcessArt.text(g, heat, 82, 22, 40, hot == 0 ? SILVER : GOLD);
        ProcessArt.text(g, watts, 132, 22, 50, GOLD);
        ProcessArt.text(g, rates().duration(), 178, 22, 40, PAPER);
        ProcessArt.text(g, energy, 80, 100, 48, SILVER);
        ProcessArt.text(g, rate, 139, 100, 61, MINT);
        if (width == 1) {
            g.fill(171, 96, 178, 97, MINT);
            g.fill(174, 93, 175, 100, MINT);
        }
    }

    @Override Component stage(double t) { return text(t < .33 ? "cast.pour" : t < .72 ? "cast.roll" : "cast.cool"); }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (regulator(x, y)) {
            tip.add(text("cast.drag", width));
            tip.add(ROLLS);
        } else if (keyAt(x, y) == 0) {
            tip.add(text("cast.compare"));
            tip.add(DIRECT);
        } else if (inside(x, y, 105, 20, 95, 13)) tip.add(hint("chill_roll.power"));
    }
}
