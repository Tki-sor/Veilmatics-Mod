package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.HotBlast.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.BlastGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.BlastStoveBlock;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.material.Fluids;

/// Each socket in the drawing corresponds to a real mounting face. A live
/// furnace can lend the drawing its shape without changing the built machine.
final class BlastPlate extends ProcessPlate {
    private static final int SAMPLE = 2 | 0x15 << BANK_SHIFT;
    private static final String FEED = "blast.feed", FUEL = "blast.fuel", RESULT = "blast.result",
            JACKET = "blast.jacket", SECTION = "blast.section", STOVE = "blast.stove", WATER_SLOT = "blast.water";
    private final int material;
    private final boolean electric;
    private int lastCode = -1;
    private Load load;
    private Component power, time, water, speed;
    private final java.util.IdentityHashMap<IRecipeSlotDrawable, Load> displayed = new java.util.IdentityHashMap<>();

    static String page(int code) {
        int metal = code & METAL;
        if (metal == STEEL) return "steel";
        boolean copper = metal == COPPER || metal == 0 && (code >>> 12 & 3) == 2;
        return (coils(code) > 0 ? "electric_" : "") + ((code & CRUSHED) != 0 ? "ore_" : "")
                + (copper ? "copper" : "iron");
    }

    static List<MachineRecipe> recipes() {
        return List.of(
                recipe(IRON, Items.RAW_IRON, Items.IRON_INGOT),
                recipe(COPPER, Items.RAW_COPPER, Items.COPPER_INGOT),
                recipe(IRON | CRUSHED, ContentRegistry.CRUSHED_IRON.get(), Items.IRON_INGOT),
                recipe(COPPER | CRUSHED, ContentRegistry.CRUSHED_COPPER.get(), Items.COPPER_INGOT),
                recipe(STEEL, ContentRegistry.IRON_PLATE.get(), ContentRegistry.STEEL_PLATE.get()),
                electric(IRON, Items.RAW_IRON, Items.IRON_INGOT),
                electric(COPPER, Items.RAW_COPPER, Items.COPPER_INGOT),
                electric(IRON | CRUSHED, ContentRegistry.CRUSHED_IRON.get(), Items.IRON_INGOT),
                electric(COPPER | CRUSHED, ContentRegistry.CRUSHED_COPPER.get(), Items.COPPER_INGOT));
    }

    private static MachineRecipe electric(int material, ItemLike feed, ItemLike product) {
        int code = SAMPLE | equipment(2 << 12) | material;
        var batch = HotBlast.load(code);
        return card(Machine.BLAST, page(code), "blast." + page(code),
                List.of(stack(REAR, feed, batch.size())),
                List.of(stack(TOP, ContentRegistry.BLAST_SECTION_ITEM.get(), batch.column().courses()),
                        stack(RIGHT, ContentRegistry.INDUCTION_COIL_ITEM.get(), batch.coils()),
                        stack(LEFT, ContentRegistry.BLAST_STOVE_ITEM.get(), batch.stoves())),
                List.of(stack(FRONT, product, batch.output())),
                new ProcessStats(ProcessStats.Power.GRID_IN, batch.workJ(), batch.ticks(), 0),
                List.of(MachineRecipes.waterInput(batch.waterMb())),
                text("blast.wind"), text("blast.draw"));
    }

    private static MachineRecipe recipe(int code, ItemLike feed, ItemLike product) {
        var batch = HotBlast.load(SAMPLE | code);
        return card(Machine.BLAST, page(code), "blast." + page(code),
                List.of(stack(REAR, feed, batch.size()), new Stack(RIGHT, List.of(Items.COAL, Items.CHARCOAL), batch.coal(0))),
                List.of(stack(TOP, ContentRegistry.BLAST_SECTION_ITEM.get(), batch.column().courses()),
                        stack(LEFT, ContentRegistry.BLAST_STOVE_ITEM.get(), batch.stoves())),
                List.of(stack(FRONT, product, batch.output())),
                new ProcessStats(ProcessStats.Power.GRID_IN, batch.workJ(), batch.ticks(), 0),
                List.of(MachineRecipes.waterInput(batch.waterMb())),
                text("blast.banks"), text(batch.alloy() ? "blast.carbon" : batch.rich() ? "blast.yield" : "blast.charge"));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        ProcessIndicators.stack(b, INPUT, recipe.inputs().getFirst(), 44, 25, text("blast.feed")).setSlotName(FEED);
        if (recipe.id().getPath().startsWith("blast/electric_"))
            ProcessIndicators.stack(b, CRAFTING_STATION, recipe.kept().get(1), 44, 62, text("blast.coil")).setSlotName(JACKET);
        else ProcessIndicators.stack(b, INPUT, recipe.inputs().getLast(), 44, 62,
                text(recipe.id().getPath().endsWith("/steel") ? "blast.carbon" : "blast.coal")).setSlotName(FUEL);
        ProcessIndicators.stack(b, OUTPUT, recipe.outputs().getFirst(), 149, 32).setSlotName(RESULT);
        ProcessIndicators.stack(b, CRAFTING_STATION, recipe.kept().getFirst(), 145, 72, text("blast.height")).setSlotName(SECTION);
        ProcessIndicators.stack(b, CRAFTING_STATION, recipe.kept().getLast(), 173, 72, text("blast.banks")).setSlotName(STOVE);
        var liquid = recipe.liquids().getFirst();
        b.addSlot(liquid.role(), 11, 29).setSlotName(WATER_SLOT)
                .setFluidRenderer(2 * bucket, false, 14, 50).add(liquid.fluid(), bucket * liquid.millibuckets() / 1000)
                .addRichTooltipCallback(ProcessLayout.hint(text("blast.water")));
    }

    BlastPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("plate.mode.regular"), text("blast.save")), new Track(72, 108, 72));
        electric = recipe.id().getPath().startsWith("blast/electric_");
        var feed = recipe.inputs().getFirst().alternatives().getFirst().asItem();
        material = feed == Items.RAW_IRON ? IRON : feed == Items.RAW_COPPER ? COPPER
                : feed == ContentRegistry.CRUSHED_IRON.get() ? IRON | CRUSHED
                : feed == ContentRegistry.CRUSHED_COPPER.get() ? COPPER | CRUSHED : STEEL;
    }

    void inspect(int sample, int jackets) {
        if (!HotBlast.read(sample).ready()) return;
        selectUpgrade((sample & GENTLE) != 0);
        set(sample & 7, banks(sample), electric ? jackets : 0);
    }

    private int shape() { return preview().setting(0, SAMPLE); }

    private int winding() { return preview().setting(1, electric ? 2 : 0); }

    private void set(int height, int mask, int jackets) {
        if (material == STEEL && Integer.bitCount(mask) < 3) return;
        if ((mask & jackets) != 0 || electric != (jackets != 0)) return;
        preview().settingAt(0, height | mask << BANK_SHIFT);
        preview().settingAt(1, jackets);
        sync();
    }

    @Override void selectUpgrade(boolean eco) {
        super.selectUpgrade(eco);
        sync();
    }

    private void sync() {
        int code = shape() | equipment(winding() << 12) | material | (upgraded() ? GENTLE : 0);
        if (lastCode == code) return;
        lastCode = code;
        load = HotBlast.load(code);
        preview().cycleTicks(load.ticks(), now());
        power = Component.literal(EngineeringUnits.power(load.watts()));
        time = Component.literal(EngineeringUnits.duration(load.ticks() / 20.0));
        water = Component.literal(EngineeringUnits.volume(load.waterMb()));
        speed = Component.literal(EngineeringUnits.perMinute(1200.0 * load.output() / load.ticks()));
    }

    @Override boolean adjustable(IRecipeSlotDrawable slot) { return true; }

    @Override void displayOrder(IRecipeSlotDrawable slot) {
        if (displayed.put(slot, load) == load) return;
        slot.clearDisplayOverrides();
        String id = slot.getSlotName().orElse("");
        var display = slot.createDisplayOverrides();
        switch (id) {
            case FEED -> display.add(new ItemStack(recipe.inputs().getFirst().alternatives().getFirst(), load.size()));
            case RESULT -> display.add(new ItemStack(recipe.outputs().getFirst().alternatives().getFirst(), load.output()));
            case FUEL -> {
                display.add(new ItemStack(Items.COAL, load.coal(0)));
                display.add(new ItemStack(Items.CHARCOAL, load.coal(0)));
            }
            case JACKET -> display.add(new ItemStack(ContentRegistry.INDUCTION_COIL_ITEM.get(), load.coils()));
            case STOVE -> display.add(new ItemStack(ContentRegistry.BLAST_STOVE_ITEM.get(), Math.max(1, load.stoves())));
            case SECTION -> display.add(new ItemStack(ContentRegistry.BLAST_SECTION_ITEM.get(), load.column().courses()));
            case WATER_SLOT -> display.add(Fluids.WATER, load.waterMb());
        }
    }

    private static int x(int bit) { return (bit & 2) == 0 ? 66 + (bit & 1) * 9 : 120 + (bit & 1) * 9; }
    private static int y(int bit) { return 47 - 11 * (bit / 4); }

    @Override int keyAt(double mx, double my) {
        for (int i = 0; i < MAX; i++) if (inside(mx, my, 75 + 18 * i, 83, 17, 13)) return 12 + i;
        for (int bit = 0; bit < 4 * (shape() & 7); bit++)
            if (inside(mx, my, x(bit), y(bit), 9, 10)) return bit;
        return -1;
    }

    @Override void pressKey(int key) {
        if (key < 12) {
            int bit = 1 << key, fans = banks(shape()), coils = winding();
            if (!electric) set(shape() & 7, fans ^ bit, 0);
            else if ((coils & bit) != 0) set(shape() & 7, fans, coils ^ bit);
            else if ((fans & bit) != 0) set(shape() & 7, fans ^ bit, coils | bit);
            else set(shape() & 7, fans | bit, coils);
        } else {
            int h = key - 11;
            int mask = banks(shape()) & (1 << (4 * h)) - 1;
            if (material == STEEL && Integer.bitCount(mask) < 3) mask = 7;
            int coils = winding() & (1 << (4 * h)) - 1;
            if (electric && coils == 0) {
                coils = 1 << (Integer.numberOfTrailingZeros(winding()) & 3);
                mask &= ~coils;
            }
            set(h, mask, coils);
        }
    }

    @Override void describeMode(ITooltipBuilder tip, boolean eco, Ratings readings) {
        var sample = new Load(new HotBlast(shape() & 7, eco), Integer.bitCount(banks(shape())), material,
                Integer.bitCount(winding()), 0);
        tip.add(text("blast.rate", EngineeringUnits.energy(sample.workJ()), EngineeringUnits.duration(sample.ticks() / 20.0),
                EngineeringUnits.power(sample.watts())));
    }

    @Override Component stage(double phase) { return text(phase < .2 ? "blast.heat" : phase < .76 ? "blast.smelt" : "blast.cast"); }

    @Override void describeProcess(ITooltipBuilder tip, double mx, double my) {
        sync();
        int key = keyAt(mx, my);
        if (key >= 12) {
            tip.add(text("blast.height"));
        } else if (key >= 0) {
            boolean fitted = (banks(shape()) & 1 << key) != 0;
            tip.add(text("blast.level", 1 + key / 4,
                    Component.translatable("machine_ports.veilmatics.world." + BlastStoveBlock.radial(key).getName())));
            if (electric) tip.add(text(fitted ? "blast.add_coil" : (winding() & 1 << key) == 0 ? "blast.add"
                    : load.coils() == 1 ? "blast.keep_coil" : "blast.unwind"));
            else tip.add(text(!fitted ? "blast.add" : load.alloy() && load.stoves() == 3 ? "blast.locked" : "blast.remove"));
        } else if (my >= 19 && mx < 70) {
            tip.add(electric ? text("blast.electric_rate", EngineeringUnits.energy(load.makeUpJ()))
                    : load.alloy() ? text("blast.carbon") : text("blast.fuel", load.column().castsPerFuel(), load.heat()));
        } else if (my >= 19) {
            tip.add(text("blast.rate", EngineeringUnits.energy(load.workJ()), time, power));
            tip.add(text(load.rich() ? "blast.yield" : "blast.banks"));
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        sync();
        int mask = banks(shape());
        double p = frame.phase();
        BlastGauge.tower(g, load.column(), 0, p * 32, true, p > .76 && p < .95);
        for (int i = 0; i < load.column().courses() * 4; ++i) {
            int x = x(i), y = y(i);
            boolean fitted = (mask & 1 << i) != 0;
            if ((winding() & 1 << i) != 0) {
                g.fill(x, y, x + 8, y + 10, overKey(i) ? MINT : INK);
                g.fill(x + 1, y + 1, x + 7, y + 9, 0xff344c52);
                for (int j = 2; j < 8; j += 2) g.fill(x + 1, y + j, x + 7, y + j + 1, GOLD);
                g.fill(x + 3, y + 8 - (int)(7 * p), x + 5, y + 9, MINT);
                continue;
            }
            g.fill(x, y, x + 8, y + 10, overKey(i) ? MINT : INK);
            g.fill(x + 1, y + 1, x + 7, y + 9, fitted ? 0xff9e542d : 0xff25414a);
            g.fill(x + 2, y + 4, x + 6, y + 5, fitted ? GOLD : SILVER);
            if (!fitted) g.fill(x + 4, y + 2, x + 5, y + 7, SILVER);
            else g.fill(x + 2, y + 1, x + 6, y + 2, GOLD);
        }
        for (int i = 0; i < MAX; i++) {
            int x = 75 + 18 * i;
            boolean active = i + 1 == load.column().courses();
            g.fill(x, 83, x + 17, 96, overKey(12 + i) ? 0xff3c5963 : INK);
            g.fill(x, 95, x + 17, 96, active ? GOLD : SILVER);
            ProcessArt.text(g, HEIGHTS[i], x + 8, 85, 14, active ? GOLD : PAPER);
        }
        ProcessArt.text(g, water, 18, 84, 33, WATER);
        ProcessArt.text(g, speed, 168, 53, 55, MINT);
        ProcessArt.text(g, power, 42, 104, 50, GOLD);
        ProcessArt.text(g, time, 173, 104, 45, PAPER);
        ProcessIndicators.rail(g, 73, 108, 69, frame.phase(), MINT);
        if (!load.bulk()) ProcessArt.text(g, ZERO, 192, 84, 10, SILVER);
    }

    private static final Component[] HEIGHTS = {Component.literal("1"), Component.literal("2"), Component.literal("3")};
    private static final Component ZERO = Component.literal("×0");
}
