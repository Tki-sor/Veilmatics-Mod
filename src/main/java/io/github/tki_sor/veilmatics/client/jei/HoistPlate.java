package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;
import static mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.HoistGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.HydroHoistBlock;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.HydraulicLift;
import java.util.IdentityHashMap;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;

/// The drawing reads the real lift's height and number of return trays. It
/// never writes a new shape, ore reserve or water level back to the machine.
final class HoistPlate extends ProcessPlate {
    private static final HydraulicLift SAMPLE = new HydraulicLift(2, 4);
    private static final String FRAME = "hoist.frame", TRAY = "hoist.tray", ORE = "hoist.ore", TANK = "hoist.water";
    private static final int SLIDE = 144, RANGE = 51;
    private static final Component[] LEVELS = {Component.literal("1"), Component.literal("2"),
            Component.literal("3"), Component.literal("4")};
    private final IdentityHashMap<IRecipeSlotDrawable, HydraulicLift> displayed = new IdentityHashMap<>();
    private HydraulicLift lift = SAMPLE;
    private int code = -1;
    private Component power, water, rate, count;

    static MachineRecipe recipe(boolean copper) {
        String ore = copper ? "copper" : "iron";
        return card(Machine.MINING, "hoist_" + ore, "hoist." + ore, List.of(),
                List.of(stack(REAR, ContentRegistry.POWERED_MINE_ITEM.get(), 1),
                        stack(BOTTOM, ContentRegistry.HYDRO_HOIST_ITEM.get(), 1),
                        stack(TOP, ContentRegistry.HOIST_FRAME_ITEM.get(), SAMPLE.tiers()),
                        stack(LEFT, ContentRegistry.RETURN_TRAY_ITEM.get(), SAMPLE.trays())),
                List.of(stack(FRONT, copper ? Items.RAW_COPPER : Items.RAW_IRON, SAMPLE.tiers())),
                new ProcessStats(ProcessStats.Power.GRID_IN, SAMPLE.joules(), HydraulicLift.PERIOD, 0),
                List.of(MachineRecipes.waterInput(SAMPLE.waterMb())),
                text("hoist.well"), text("hoist.grow"));
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        HoistGauge.base(g);
        g.fill(38, 33, 72, 59, 0xff172e38);
        socket(g, 34, 38);
        socket(g, 56, 38);
        socket(g, 37, 77);
        socket(g, 121, 77);
    }

    private static void socket(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x-2, y-2, x+18, y+18, 0xff435e69);
        g.fill(x-1, y-1, x+17, y+17, INK);
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        ProcessIndicators.retained(b, recipe.kept().get(0), 34, 38, text("hoist.well"));
        ProcessIndicators.retained(b, recipe.kept().get(1), 56, 38, text("hoist.mount"));
        ProcessIndicators.stack(b, CRAFTING_STATION, recipe.kept().get(2), 37, 77, text("hoist.grow")).setSlotName(FRAME);
        ProcessIndicators.stack(b, CRAFTING_STATION, recipe.kept().get(3), 121, 77, text("hoist.fit")).setSlotName(TRAY);
        ProcessIndicators.stack(b, OUTPUT, recipe.outputs().getFirst(), 162, 38).setSlotName(ORE);
        var liquid = recipe.liquids().getFirst();
        b.addSlot(liquid.role(), 10, 30).setSlotName(TANK)
                .setFluidRenderer(HydraulicLift.HEIGHT * bucket, false, 18, 50)
                .add(liquid.fluid(), bucket * liquid.millibuckets() / 1000)
                .addRichTooltipCallback(ProcessLayout.hint(text("hoist.intake")));
    }

    HoistPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(75, 108, 68));
    }

    void inspect(int program) {
        var existing = HydroHoistBlock.profile(program);
        if (existing != null) preview().settingAt(0, existing.pack());
    }

    private void sync() {
        int next = preview().setting(0, SAMPLE.pack());
        if (next == code) return;
        code = next;
        lift = HydraulicLift.read(code);
        power = Component.literal(EngineeringUnits.power(lift.watts()));
        water = Component.literal(EngineeringUnits.volume(lift.waterMb()));
        rate = Component.literal(EngineeringUnits.perMinute(lift.perMinute()));
        count = Component.literal(lift.trays() + " / " + capacity());
    }

    private int capacity() { return lift.tiers() * HydraulicLift.PER_TIER; }

    @Override boolean adjustable(IRecipeSlotDrawable slot) {
        return slot.getSlotName().map(id -> id.startsWith("hoist.")).orElse(false);
    }

    @Override boolean visible(IRecipeSlotDrawable slot) {
        sync();
        return lift.trays() != 0 || !TRAY.equals(slot.getSlotName().orElse(""));
    }

    @Override void displayOrder(IRecipeSlotDrawable slot) {
        if (displayed.put(slot, lift) == lift) return;
        slot.clearDisplayOverrides();
        var display = slot.createDisplayOverrides();
        switch (slot.getSlotName().orElse("")) {
            case ORE -> display.add(new ItemStack(recipe.outputs().getFirst().alternatives().getFirst(), lift.tiers()));
            case FRAME -> display.add(new ItemStack(ContentRegistry.HOIST_FRAME_ITEM.get(), lift.tiers()));
            case TRAY -> display.add(new ItemStack(ContentRegistry.RETURN_TRAY_ITEM.get(), lift.trays()));
            case TANK -> display.add(Fluids.WATER, lift.waterMb());
        }
    }

    @Override int keyAt(double x, double y) {
        for (int i = 0; i < HydraulicLift.HEIGHT; i++)
            if (inside(x, y, 57 + 15 * i, 76, 15, 18)) return i;
        return lift.trays() == 0 && inside(x, y, 121, 77, 16, 16) ? HydraulicLift.HEIGHT : -1;
    }

    @Override void pressKey(int key) {
        sync();
        int height = key == HydraulicLift.HEIGHT ? lift.tiers() : key + 1;
        int trays = key == HydraulicLift.HEIGHT ? 1 : Math.min(lift.trays(), height * HydraulicLift.PER_TIER);
        preview().settingAt(0, new HydraulicLift(height, trays).pack());
        sync();
    }

    @Override boolean regulator(double x, double y) { return inside(x, y, SLIDE-3, 75, RANGE+7, 20); }
    @Override void adjust(double x, double y) {
        sync();
        int trays = (int)Math.round(Math.clamp((x - SLIDE) / RANGE, 0, 1) * capacity());
        if (trays == lift.trays()) return;
        preview().settingAt(0, new HydraulicLift(lift.tiers(), trays).pack());
        sync();
    }

    @Override Component stage(double p) {
        return text(p < .18 ? "hoist.fill" : p < .84 ? "hoist.raise" : "hoist.release");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        sync();
        if (regulator(x, y) || keyAt(x, y) == HydraulicLift.HEIGHT) {
            tip.add(HoistGauge.recovery(lift));
            tip.add(text("hoist.fit"));
        } else if (keyAt(x, y) >= 0) {
            tip.add(text("hoist.grow"));
        } else if (inside(x, y, 73, 19, 71, 55)) {
            tip.add(HoistGauge.stats(lift));
            tip.add(text("hoist.rate", EngineeringUnits.energy(lift.joules()), water));
            tip.add(HoistGauge.recovery(lift));
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        sync();
        float phase = frame.phase();
        float progress = Math.clamp((phase - .18f) / .66f, 0f, 1f);
        if (phase > .92f) progress = (1f - phase) / .08f;
        HoistGauge.tower(g, lift, progress, true, false);
        for (int i = 0; i < HydraulicLift.HEIGHT; i++) {
            int x = 57 + i * 15;
            boolean selected = lift.tiers() == i + 1;
            g.fill(x, 76, x+14, 94, overKey(i) ? 0xff3c5963 : INK);
            g.fill(x, 92, x+14, 94, selected ? GOLD : 0xff435e69);
            ProcessArt.text(g, LEVELS[i], x+7, 80, 12, selected ? GOLD : PAPER);
        }
        if (lift.trays() == 0) {
            int color = overKey(HydraulicLift.HEIGHT) ? GOLD : SILVER;
            g.fill(125, 84, 133, 86, color);
            g.fill(128, 81, 130, 89, color);
        }
        ProcessArt.text(g, count, 170, 74, 52, adjusting() ? PAPER : SILVER);
        ProcessIndicators.rail(g, SLIDE, 89, RANGE+1, (float)lift.trays()/capacity(), WATER);
        int thumb = SLIDE + Math.round((float)RANGE * lift.trays()/capacity());
        g.fill(thumb-1, 85, thumb+2, 94, adjusting() ? MINT : GOLD);
        ProcessArt.text(g, water, 18, 84, 32, WATER);
        ProcessArt.text(g, rate, 170, 58, 56, MINT);
        ProcessArt.text(g, power, 42, 104, 51, GOLD);
        ProcessArt.text(g, rates().duration(), 173, 104, 46, PAPER);
        ProcessIndicators.rail(g, 75, 108, 68, phase, MINT);
    }
}
