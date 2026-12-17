package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.KilnGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.KilnCycle;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// Four practical cold-start loads with separate inlet, fuel and discharge.
/// Heat left after the firing stays banked; the fuel icon is not a per-log cost.
final class KilnPlate extends ProcessPlate {
    private static final String WOOD = "kiln.wood", CARBON = "kiln.out", CHAMBER = "kiln.chamber";
    private static final int[] MASKS = { 0, 4, 4 | 8, 4 | 8 | 2 };
    private static final Component[] COUNTS = {
            Component.literal("1"), Component.literal("2"), Component.literal("3"), Component.literal("4")
    };
    private static final Component STORED = Component.translatable("machine_ports.veilmatics.gauge.kiln.heat");
    private static final Component MOUNT = Component.translatable("tooltip.veilmatics.item.kiln_chamber.mount");
    private static final Component PLAN = Component.translatable("tooltip.veilmatics.item.charcoal_kiln.fuel");
    private final IdentityHashMap<IRecipeSlotDrawable, Integer> displayed = new IdentityHashMap<>();
    private final boolean reclaimed;
    private int size, retained;
    private Component rate = Component.empty(), left = Component.empty();

    static List<MachineRecipe> recipes() {
        var logs = new ArrayList<Item>();
        for (var log : BuiltInRegistries.ITEM.getTagOrEmpty(ItemTags.LOGS_THAT_BURN))
            logs.add(log.value());
        if (logs.isEmpty()) logs.add(Items.OAK_LOG);
        var feed = new Stack(Port.REAR, logs, MASKS.length);
        var extra = stack(Port.TOP, ContentRegistry.KILN_CHAMBER_ITEM.get(), MASKS.length - 1);
        var recovery = new Stack(Port.LEFT, List.of(ContentRegistry.HEAT_BRIDGE_ITEM.get(),
                ContentRegistry.RECUPERATOR_ITEM.get()), 1);
        var fuel = new Stack(Port.BOTTOM, List.of(Items.COAL, Items.CHARCOAL), 1);
        var product = List.of(stack(Port.FRONT, Items.CHARCOAL, MASKS.length));
        var cycle = ProcessStats.unpowered(KilnCycle.TICKS);
        return List.of(MachineRecipes.card(Machine.CARBONIZATION, "heat", "kiln.heat",
                        List.of(feed), List.of(extra, recovery), product, cycle, text("kiln.bridge"), PLAN),
                MachineRecipes.card(Machine.CARBONIZATION, "fuel", "kiln.fuel",
                        List.of(feed, fuel), List.of(extra), product, cycle,
                        Component.translatable("tooltip.veilmatics.item.charcoal_kiln.hold"), PLAN),
                StokerPlate.lesson(false), StokerPlate.lesson(true));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        ProcessIndicators.stack(b, INPUT, recipe.inputs().getFirst(), 12, 30, text("kiln.logs")).setSlotName(WOOD);
        ProcessIndicators.stack(b, OUTPUT, recipe.outputs().getFirst(), 175, 52).setSlotName(CARBON);
        ProcessIndicators.stack(b, CRAFTING_STATION, recipe.kept().getFirst(), 161, 25, MOUNT).setSlotName(CHAMBER);
        if (recipe.inputs().size() == 1)
            ProcessIndicators.retained(b, recipe.kept().getLast(), 12, 72, text("kiln.bridge"), PLAN);
        else ProcessIndicators.stack(b, INPUT, recipe.inputs().getLast(), 12, 72, PLAN);
    }

    KilnPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(62, 88, 69));
        reclaimed = recipe.inputs().size() == 1;
    }

    private void sync() {
        int n = Math.clamp(preview().setting(0, MASKS.length), 1, MASKS.length);
        if (n == size) return;
        size = n;
        retained = new KilnCycle(0, size, reclaimed, !reclaimed).left();
        rate = Component.literal(EngineeringUnits.perMinute(KilnCycle.fullRate(size - 1)));
        left = Component.literal("×" + retained);
    }

    void inspect(int capacity) {
        preview().settingAt(0, Math.clamp(capacity, 1, MASKS.length));
        sync();
    }

    @Override boolean regulator(double x, double y) { return inside(x, y, 61, 20, 80, 14); }
    @Override void adjust(double x, double y) { inspect(1 + (int) (x - 61) / 20); }
    @Override boolean adjustable(IRecipeSlotDrawable slot) {
        return switch (slot.getSlotName().orElse("")) {
            case WOOD, CARBON, CHAMBER -> true;
            default -> false;
        };
    }

    @Override boolean visible(IRecipeSlotDrawable slot) {
        sync();
        return size > 1 || !slot.getSlotName().orElse("").equals(CHAMBER);
    }

    @Override void displayOrder(IRecipeSlotDrawable slot) {
        sync();
        if (Integer.valueOf(size).equals(displayed.put(slot, size))) return;
        slot.clearDisplayOverrides();
        var display = slot.createDisplayOverrides();
        switch (slot.getSlotName().orElse("")) {
            case WOOD -> {
                for (var log : recipe.inputs().getFirst().alternatives()) display.add(new ItemStack(log, size));
            }
            case CARBON -> display.add(new ItemStack(Items.CHARCOAL, size));
            case CHAMBER -> display.add(new ItemStack(ContentRegistry.KILN_CHAMBER_ITEM.get(), size - 1));
        }
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff192f37);
        g.fill(22, 35, 57, 41, INK);
        g.fill(22, 37, 57, 39, SILVER);
        g.fill(22, 77, 57, 83, INK);
        g.fill(147, 56, 177, 63, INK);
        g.fill(147, 59, 177, 60, 0xff48616a);
        CrusherGauge.socket(g, 12, 30, SILVER);
        CrusherGauge.socket(g, 12, 72, recipe.inputs().size() == 1 ? MINT : GOLD);
        CrusherGauge.socket(g, 175, 52, MINT);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        sync();
        int mask = MASKS[size - 1], heat = reclaimed ? MINT : GOLD;
        float t = frame.phase();
        g.fill(30, 79, 55, 81, heat);
        int end = 147 + Math.round(21 * t);
        if (end > 147) g.fill(147, 58, end, 61, MINT);
        for (int i = 0; i < 4; i++) g.fill(170 - i, 59 - i, 172 - i, 61 + i, t > .89f ? MINT : SILVER);
        if (size > 1) CrusherGauge.socket(g, 161, 25, GOLD);
        KilnGauge.section(g, mask, mask, true, true, t, reclaimed, false);
        for (int i = 0; i < MASKS.length; ++i) {
            int x = 61 + 20 * i;
            g.fill(x, 21, x + 19, 33, i == size - 1 ? 0xff854f34 : INK);
            g.fill(x, 32, x + 19, 33, i < size ? GOLD : 0xff425762);
            ProcessArt.text(g, COUNTS[i], x + 9, 22, 16, i < size ? PAPER : SILVER);
        }
        ProcessArt.text(g, rates().duration(), 164, 82, 53, PAPER);
        ProcessArt.text(g, rate, 166, 101, 64, MINT);
        ProcessArt.text(g, STORED, 21, 101, 36, SILVER);
        int source = reclaimed ? KilnCycle.LOGS_PER_BRIDGE : KilnCycle.LOGS_PER_FUEL;
        for (int i = 0; i < source; i++) {
            int x = 45 + 64 * i / source, right = 44 + 64 * (i + 1) / source;
            g.fill(x, 101, right, 110, INK);
            g.fill(x + 1, 103, right - 1, 108, i < retained ? heat : 0xff374c54);
        }
        ProcessArt.text(g, left, 121, 101, 22, retained == 0 ? SILVER : heat);
    }

    @Override Component stage(double phase) { return text(phase < .76 ? "kiln.seal" : "kiln.draw"); }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        sync();
        if (regulator(x, y) || inside(x, y, 56, 35, 89, 48)) {
            tip.add(text("kiln.load"));
            tip.add(Component.translatable("machine_ports.veilmatics.gauge.kiln.rate", size, KilnCycle.fullRate(size - 1)));
            tip.add(MOUNT);
        } else if (inside(x, y, 3, 94, 130, 22)) {
            tip.add(Component.translatable("machine_ports.veilmatics.gauge.kiln.store", retained));
            tip.add(PLAN);
        }
    }
}
