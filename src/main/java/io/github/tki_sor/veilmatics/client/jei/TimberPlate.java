package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.TimberMillBlock.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.TimberCutaway;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.IdentityHashMap;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;


final class TimberPlate extends ProcessPlate {
    private static final Component SAW = hint("timber_mill.purpose"), CROWN = hint("pulp_screen.frame");
    private static final Component COST = hint("pulp_screen.cost");
    private static final Component[] AMOUNTS = java.util.stream.IntStream.rangeClosed(1, MAX)
            .mapToObj(x -> (Component)Component.literal(Integer.toString(x))).toArray(Component[]::new);
    private static final Component[] VOLUMES = java.util.stream.IntStream.rangeClosed(0, MAX)
            .mapToObj(x -> (Component)Component.literal(EngineeringUnits.volume(water(x)))).toArray(Component[]::new);
    private static final String COUNT = "resaw.screen", TANK = "veilmatics.resaw.water", PAPER_OUT = "resaw.paper";
    private final IdentityHashMap<IRecipeSlotDrawable, Integer> shown = new IdentityHashMap<>();

    static final class Mark implements IDrawable {
        private final ItemStack head = ContentRegistry.TIMBER_MILL_ITEM.get().getDefaultInstance();
        @Override public int getWidth() { return 16; }
        @Override public int getHeight() { return 16; }
        @Override public void draw(GuiGraphicsExtractor g, int x, int y) { g.item(head, x, y); }
    }

    private static Component hint(String id) { return Component.translatable("tooltip.veilmatics.item." + id); }
    static String key(Species wood) { return BuiltInRegistries.ITEM.getKey(wood.planks()).getPath(); }

    static List<MachineRecipe> recipes() {
        return TREES.stream().map(wood -> MachineRecipes.card(Machine.RESAW, key(wood), "timber.saw",
                List.of(new MachineRecipe.Stack(Port.REAR, List.of(wood.log(), wood.wood(), wood.peeled(), wood.heart()), 1)),
                List.of(stack(Port.TOP, ContentRegistry.PULP_SCREEN_ITEM.get(), 1)),
                List.of(stack(Port.FRONT, wood.planks(), PLANKS), stack(Port.RIGHT, Items.PAPER, 1)),
                new ProcessStats(ProcessStats.Power.GRID_IN, WORK_J, CYCLE, 0),
                List.of(new MachineRecipe.Liquid(INPUT, Fluids.WATER, water(1))), SAW, CROWN, COST)).toList();
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe r, long bucket) {
        ProcessIndicators.stack(b, INPUT, r.inputs().getFirst(), 12, 45);
        ProcessIndicators.stack(b, OUTPUT, r.outputs().getFirst(), 176, 45);
        ProcessIndicators.stack(b, OUTPUT, r.outputs().getLast(), 176, 76).setSlotName(PAPER_OUT);
        ProcessIndicators.stack(b, CRAFTING_STATION, r.kept().getFirst(), 12, 95, CROWN).setSlotName(COUNT);
        ProcessLayout.liquid(b, r.liquids().getFirst(), bucket, "resaw.water", 12, 67, 16, 21);
    }

    TimberPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("timber.dry"), text("timber.wet")), new Track(50, 91, 104), CYCLE);
    }

    void focus(IFocusGroup focus) {
        for (var f : focus.getAllFocuses()) {
            var typed = f.getTypedValue();
            if (typed.getItemStack().filter(s -> s.is(ContentRegistry.PULP_SCREEN_ITEM.get()) || s.is(Items.PAPER)).isPresent()
                    || typed.getIngredient(mezz.jei.api.neoforge.NeoForgeTypes.FLUID_STACK)
                    .filter(fluid -> fluid.getFluid() == Fluids.WATER).isPresent()) {
                selectUpgrade(true);
                return;
            }
        }
    }

    void inspect(int count) {
        selectUpgrade(count > 0);
        preview().settingAt(0, Math.clamp(count, 1, MAX));
    }

    int count() { return upgraded() ? Math.clamp(preview().setting(0, 1), 1, MAX) : 0; }
    @Override boolean regulator(double x, double y) { return inside(x, y, 45, 20, 112, 14); }
    @Override void adjust(double x, double y) { inspect(1 + (int)(x - 45) / 14); }
    @Override boolean visible(IRecipeSlotDrawable slot) { return upgraded(); }
    @Override boolean adjustable(IRecipeSlotDrawable slot) {
        return switch (slot.getSlotName().orElse("")) {
            case TANK, PAPER_OUT, COUNT -> true;
            default -> false;
        };
    }
    @Override void displayOrder(IRecipeSlotDrawable slot) {
        int n = count();
        if (Integer.valueOf(n).equals(shown.put(slot, n))) return;
        slot.clearDisplayOverrides();
        var display = slot.createDisplayOverrides();
        switch (slot.getSlotName().orElse("")) {
            case TANK -> display.add(Fluids.WATER, water(n));
            case PAPER_OUT -> display.add(new ItemStack(Items.PAPER, sheets(n)));
            case COUNT -> display.add(new ItemStack(ContentRegistry.PULP_SCREEN_ITEM.get(), n));
        }
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe r) {
        g.fill(0, 19, 204, 122, 0xff172c33);
        g.fill(26, 50, 178, 56, INK);
        g.fill(27, 52, 54, 54, GOLD);
        g.fill(152, 52, 177, 54, 0xff445f67);
        CrusherGauge.socket(g, 12, 45, SILVER);
        CrusherGauge.socket(g, 176, 45, MINT);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        int n = count();
        for (int i = 0; i < MAX; i++) {
            int x = 45 + 14 * i;
            g.fill(x, 21, x + 13, 33, i < n ? 0xff75462e : INK);
            g.fill(x, 32, x + 13, 33, i < n ? GOLD : 0xff385962);
            ProcessArt.text(g, AMOUNTS[i], x + 6, 22, 12, i < n ? PAPER : SILVER);
        }
        float t = frame.phase();
        if (n > 0) {
            g.fill(27, 76, 120, 81, INK);
            g.fill(28, 77, 119, 79, 0xff56a9c7);
            g.fill(10, 65, 30, 90, INK);
            g.fill(11, 66, 29, 89, 0xff24424b);
            g.fill(147, 79, 177, 84, INK);
            g.fill(147, 80, 177, 82, 0xff96815b);
            CrusherGauge.socket(g, 12, 95, GOLD);
            CrusherGauge.socket(g, 176, 76, MINT);
            ProcessArt.text(g, VOLUMES[n], 58, 66, 50, 0xff83c8e2);
        }
        TimberCutaway.draw(g, 52, 37, t, true, n, true, 0);
        g.fill(152, 52, 152 + Math.round(17*t), 54, MINT);
        for (int i=0; i < 4; i++) g.fill(171 - i, 53 - i, 173 - i, 54 + i, MINT);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean wet, Ratings r) { tip.add(wet ? COST : SAW); }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (regulator(x, y)) {
            tip.add(reading(1 + (int)(x - 45) / 14));
            tip.add(CROWN);
        } else if (inside(x, y, 32, 36, 141, 51)) {
            tip.add(reading(count()));
            tip.add(upgraded() ? COST : SAW);
        }
    }
}
