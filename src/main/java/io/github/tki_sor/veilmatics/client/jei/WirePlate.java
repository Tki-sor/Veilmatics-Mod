package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.WireMillBlock.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.WireCutaway;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.IdentityHashMap;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// One axle can carry one spindle. A second motor may assist it in the
/// same half-second, so the extra head changes the bill, not the clock.
final class WirePlate extends ProcessPlate {
    private static final Component DRIVE = hint("wire_mill.drive"), POWER = hint("winding_head.power");
    private static final Component MOUNT = hint("winding_head.attach");
    private static final Component[] NUMBERS = {Component.literal("1"), Component.literal("2"), Component.literal("3")};
    private final IdentityHashMap<IRecipeSlotDrawable, Integer> shown = new IdentityHashMap<>();
    private final boolean coil, strip, payoff;
    private final ItemStack cable = ContentRegistry.POWER_CABLE_ITEM.get().getDefaultInstance();
    private int n, driven;
    private Component energy = Component.empty(), watts = Component.empty(), rate = Component.empty();

    static final class Mark implements IDrawable {
        private final ItemStack spool = ContentRegistry.MOTOR_COIL.get().getDefaultInstance();
        @Override public int getWidth() { return 16; }
        @Override public int getHeight() { return 16; }
        @Override public void draw(GuiGraphicsExtractor g, int x, int y) { g.item(spool, x, y); }
    }

    private static Component hint(String part) { return Component.translatable("tooltip.veilmatics.item." + part); }

    static List<MachineRecipe> recipes() {
        return List.of(run("ingot", Items.COPPER_INGOT, 1), run("strip", ContentRegistry.COPPER_STRIP.get(), 2),
                run("coil", ContentRegistry.COPPER_WIRE.get(), 1), run("payoff", ContentRegistry.COPPER_STRIP.get(), 1));
    }

    private static MachineRecipe run(String id, Item input, int yield) {
        boolean payoff = id.equals("payoff"), winding = payoff || input == ContentRegistry.COPPER_WIRE.get();
        var drive = new MachineRecipe.Stack(Port.BOTTOM, List.of(ContentRegistry.POWER_CABLE_ITEM.get(),
                ContentRegistry.SHAFT_ITEM.get()), 1);
        var output = winding ? ContentRegistry.MOTOR_COIL.get() : ContentRegistry.COPPER_WIRE.get();
        return MachineRecipes.card(Machine.WIREWORK, id, "wire." + id,
                List.of(stack(Port.REAR, input, winding && !payoff ? 2 : 1)),
                payoff ? List.of(drive, stack(Port.TOP, ContentRegistry.WINDING_HEAD_ITEM.get(), 1), stack(Port.LEFT, ContentRegistry.STRIP_PAYOFF_ITEM.get(), 1))
                        : winding ? List.of(drive, stack(Port.TOP, ContentRegistry.WINDING_HEAD_ITEM.get(), 1)) : List.of(drive),
                List.of(stack(Port.FRONT, output, yield)), new ProcessStats(ProcessStats.Power.GRID_IN, payoff ? WORK_J * 2 : WORK_J, payoff ? CYCLE * 2 : CYCLE, 0),
                payoff ? hint("strip_payoff.purpose") : winding ? hint("winding_head.purpose") : hint("wire_mill.purpose"), winding ? POWER : DRIVE);
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe r, long bucket) {
        boolean coil = r.kept().size() > 1;
        ProcessIndicators.stack(b, INPUT, r.inputs().getFirst(), 12, 49).setSlotName("wire.feed");
        ProcessIndicators.stack(b, OUTPUT, r.outputs().getFirst(), 176, 49).setSlotName("wire.product");
        ProcessIndicators.stack(b, CRAFTING_STATION, r.kept().getFirst(), 12, 95, coil ? POWER : DRIVE)
                .setSlotName("wire.drive");
        if (coil) ProcessIndicators.stack(b, CRAFTING_STATION, r.kept().get(1), 176, 95, MOUNT)
                .setSlotName("wire.mount");
        if (r.kept().size() == 3) ProcessIndicators.stack(b, CRAFTING_STATION, r.kept().get(2), 12, 71,
                hint("strip_payoff.feed")).setSlotName("wire.payoff");
    }

    WirePlate(MachineRecipe recipe) {
        super(recipe, new Modes("electric", "shaft"), new Track(50, 85, 104), recipe.stats().previewTicks());
        coil = recipe.kept().size() > 1;
        payoff = recipe.kept().size() == 3;
        strip = recipe.outputs().getFirst().count() == 2;
    }

    void inspect(int count, boolean water) {
        selectUpgrade(water);
        preview().settingAt(0, Math.clamp(count, 1, 3));
        sync();
    }

    private void sync() {
        // Feed and discharge each need a free face. A shared axle + cable
        // leave two sockets, and an electric-only drive leaves three.
        int lanes = coil ? Math.clamp(preview().setting(0, 1), 1, upgraded() ? 2 : 3) : 1;
        int electric = lanes - (upgraded() ? 1 : 0);
        if (lanes == n && driven == electric) return;
        n = lanes;
        driven = electric;
        int period = payoff ? 2 * CYCLE : CYCLE;
        int joules = driven * WORK_J * (payoff ? 2 : 1);
        energy = Component.literal(EngineeringUnits.energy(joules));
        watts = Component.literal(EngineeringUnits.power(joules * (20.0 / period)));
        rate = Component.literal(ProcessStats.Rate.at(period, 100).items(n * (strip ? 2 : 1)));
    }

    @Override boolean regulator(double x, double y) { return coil && inside(x, y, 69, 20, upgraded() ? 44 : 66, 14); }
    @Override void adjust(double x, double y) { inspect(1 + (int)(x - 69) / 22, upgraded()); }
    @Override boolean adjustable(IRecipeSlotDrawable slot) {
        return slot.getSlotName().orElse("").startsWith("wire.");
    }
    @Override void displayOrder(IRecipeSlotDrawable slot) {
        sync();
        int stamp = n * 4 + driven;
        if (Integer.valueOf(stamp).equals(shown.put(slot, stamp))) return;
        slot.clearDisplayOverrides();
        var display = slot.createDisplayOverrides();
        switch (slot.getSlotName().orElse("")) {
            case "wire.feed" -> display.add(new ItemStack(recipe.inputs().getFirst().alternatives().getFirst(), payoff ? n : coil ? 2 * n : 1));
            case "wire.product" -> display.add(new ItemStack(recipe.outputs().getFirst().alternatives().getFirst(), strip ? 2 : n));
            case "wire.payoff" -> display.add(new ItemStack(ContentRegistry.STRIP_PAYOFF_ITEM.get(), n));
            case "wire.mount" -> display.add(new ItemStack(ContentRegistry.WINDING_HEAD_ITEM.get(), n));
            case "wire.drive" -> display.add(new ItemStack(upgraded() ? ContentRegistry.SHAFT_ITEM.get() : ContentRegistry.POWER_CABLE_ITEM.get()));
        }
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe r) {
        g.fill(0, 19, 204, 122, 0xff192f37);
        g.fill(26, 54, 178, 60, INK);
        g.fill(27, 56, 54, 58, GOLD);
        g.fill(152, 56, 177, 58, 0xff445f67);
        CrusherGauge.socket(g, 12, 49, SILVER);
        CrusherGauge.socket(g, 176, 49, MINT);
        CrusherGauge.socket(g, 12, 95, GOLD);
        if (r.kept().size() == 3) CrusherGauge.socket(g, 12, 71, GOLD);
        if (r.kept().size() > 1) CrusherGauge.socket(g, 176, 95, GOLD);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        sync();
        int mask = coil ? (1 << n) - 1 : 0;
        float t = frame.phase();
        boolean draw = payoff && t < .5f;
        WireCutaway.draw(g, 52, 34, payoff ? (t * 2) % 1 : t, draw ? 0 : mask, mask, true, draw || strip, MINT,Math.round(24*(payoff?(t*2)%1:t)),mask);
        if (coil) for (int i = 0; i < (upgraded() ? 2 : 3); i++) {
            int x = 69 + i * 22;
            g.fill(x, 21, x + 21, 33, i == n - 1 ? 0xff854f34 : INK);
            g.fill(x, 32, x + 21, 33, i < n ? GOLD : 0xff425762);
            ProcessArt.text(g, NUMBERS[i], x + 10, 22, 17, i < n ? PAPER : SILVER);
        }
        g.fill(152, 56, 152 + Math.round(17 * t), 58, MINT);
        for (int i = 0; i < 4; i++) g.fill(171 - i, 57 - i, 173 - i, 59 + i, t > .85f ? MINT : SILVER);
        g.fill(49, 83, 155, 87, INK);
        g.fill(50, 84, 50 + Math.round(104 * t), 86, GOLD);
        ProcessArt.text(g, rates().duration(), 31, 24, 53, PAPER);
        ProcessArt.text(g, rate, 170, 24, 61, MINT);
        boolean shared = upgraded() && driven != 0;
        if (shared) g.item(cable, 32, 95);
        ProcessArt.text(g, watts, shared ? 78 : 68, 100, shared ? 50 : 60, driven == 0 ? MINT : GOLD);
        ProcessArt.text(g, energy, 136, 100, 60, SILVER);
    }

    @Override Component stage(double phase) {
        return payoff ? text(phase < .5 ? "wire.strip" : "wire.coil") : recipe.title();
    }
    @Override void describeMode(ITooltipBuilder tip, boolean axle, Ratings rates) { tip.add(coil ? POWER : DRIVE); }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (regulator(x, y)) {
            tip.add(MOUNT);
            tip.add(POWER);
        } else if (inside(x, y, 44, 35, 116, 45)) tip.add(hint("wire_mill.wind"));
        else if (inside(x, y, 35, 94, 134, 24)) tip.add(coil ? POWER : DRIVE);
    }
}
