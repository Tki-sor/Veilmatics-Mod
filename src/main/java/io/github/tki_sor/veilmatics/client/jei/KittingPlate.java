package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine.KITTING;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.AssemblyClock.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.server.AssemblyProgram;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.common.Internal;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// The drawing stays searchable as a real JEI recipe. Its moving cross-section
/// is a dry run; selection at a workshop never transfers an ingredient.
final class KittingPlate extends ProcessPlate {
    private static final int FRAME = 0xFF405761, STEEL = 0xFF79919B, OIL = 0xFF10232B,
            EDGE = 0xFF315159, COPPER = 0xFFB96E42, BROWN = 0xFF6E4433, PANEL = 0xFF1B3440;
    private static final String[] MACHINES = {"bed", "jig", "head", "rail", "grip"};
    private static final int BASE = cycleTicks(true);
    private static final int DEFAULT = 10;
    private static final Component PEAK = Component.literal(EngineeringUnits.power(BATCH_J * 20.0 / BASE));
    private static final Component COST = Component.literal(EngineeringUnits.energy(BATCH_J));

    static Component label(String key, Object... args) {
        return MachineRecipe.text("kit." + key, args);
    }

    static List<MachineRecipe> recipes() {
        var stations = List.of(new Stack(LEFT, LOCATOR_TABLE_ITEM.get(), 1),
                new Stack(RIGHT, JIG_TABLE_ITEM.get(), 1), new Stack(TOP, ASSEMBLY_GANTRY_ITEM.get(), 1),
                new Stack(REAR, KITTING_RAIL_ITEM.get(), 1), new Stack(BOTTOM,
                        List.of(STOCK_GRIP_ITEM.get(), PREASSEMBLY_HEAD_ITEM.get()), 1));
        var clock = new ProcessStats(ProcessStats.Power.GRID_IN, BATCH_J, BASE, BASE + pickupTicks(DEFAULT));
        return AssemblyProgram.drawings(Internal.getClientSyncedRecipes()).stream().map(bill -> {
            var name = bill.product().getDefaultInstance().getHoverName();
            int split = bill.page().indexOf('/');
            if (split >= 0) name = label(switch (bill.page().substring(split + 1)) {
                case "motor_from_windings" -> "windings";
                case "motor_from_coil" -> "coils";
                case "cable_from_wire" -> "wire";
                case "picker_from_gears" -> "gears";
                case "ore_crusher_from_press", "roll_stand_from_press" -> "refit";
                default -> "standard";
            }, name);
            else if (bill.product() == Items.RAIL) name = label("steel", name);
            else if (bill.product() == Items.HOPPER) name = label("formed", name);
            else if (bill.product() == Items.BARREL) name = label("riveted", name);
            else if (bill.product() == Items.CHEST_MINECART) name = label("running_gear", name);
            else if (bill.product() == Items.POWERED_RAIL) name = label("induction", name);
            else if (bill.product() == Items.DETECTOR_RAIL) name = label("circuit", name);
            else if (bill.product() == CELL_DOCK_ITEM.get()) name = label("coils", name);
            else if (bill.product() == SURGE_TANK_ITEM.get()) name = label("shell", name);
            else if (bill.product() == RIVER_PUMP_ITEM.get() || bill.product() == SHAFT_CLUTCH_ITEM.get()
                    || bill.product() == SHAFT_ELBOW_ITEM.get())
                name = label("gears", name);
            return new MachineRecipe(KITTING.recipeId(bill.page()), name,
                    bill.slots().stream().map(cell -> new Stack(LEFT, cell, cell.isEmpty() ? 0 : 1)).toList(),
                    stations, List.of(new Stack(FRONT, bill.product(), bill.units())),
                    List.of(label("program"), label("stock")), clock, List.of());
        }).toList();
    }

    private static int left(int i) { return 5 + (i % 3) * 20; }
    private static int top(int i) { return 47 + (i / 3) * 20; }

    private static boolean precut(Stack slot) {
        return slot.count() == 1 && slot.alternatives().size() == 1
                && AssemblyProgram.precut(slot.alternatives().getFirst().asItem());
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < MACHINES.length; i++) {
            var slot = builder.addSlot(CRAFTING_STATION, 5 + 20 * i, 23)
                    .addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(label(MACHINES[i])));
            if (i == 3) slot.setSlotName(ProcessLayout.MODULE);
            if (i == 4) slot.setSlotName(ProcessLayout.GRIP);
        }
        for (int i = 0; i < 9; i++) {
            var piece = recipe.inputs().get(i);
            if (piece.count() == 0) continue;
            builder.addSlot(INPUT, left(i), top(i)).addItemStacks(piece.displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(label(precut(piece) ? "precut" : "stock")));
        }
        var output = recipe.outputs().getFirst();
        builder.addSlot(OUTPUT, 176, 53).addItemStacks(output.displayStacks())
                .addRichTooltipCallback(output.alternatives().contains(Items.RAIL)
                        ? ProcessLayout.hint(label("branch"), label("buffer")) : ProcessLayout.hint(label("buffer")));
    }

    private static void rim(GuiGraphicsExtractor g, int x, int y, int edge) {
        g.fill(x - 2, y - 2, x + 17, y + 17, edge);
        g.fill(x - 1, y - 1, x + 16, y + 16, INK);
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, OIL);
        g.fill(0, 19, 204, 42, PANEL);
        for (int i = 0; i < 3; i++) rim(g, 5 + 20*i, 23, FRAME);
        for (int i = 0; i < 9; i++) {
            if (recipe.inputs().get(i).count() > 0) rim(g, left(i), top(i), EDGE);
            else {
                int x = left(i) + 7, y = top(i) + 7;
                g.fill(x - 2, y, x + 3, y + 1, EDGE);
                g.fill(x, y - 2, x + 1, y + 3, EDGE);
            }
        }
        // The receiving bay is off the production bed, not a tenth input.
        g.fill(166, 45, 201, 75, 0xff214942);
        g.fill(168, 47, 199, 73, INK);
        g.fill(174, 47, 193, 48, MINT);
        g.fill(66, 45, 163, 89, INK);
        g.fill(66, 88, 163, 89, EDGE);
        g.fill(67, 81, 162, 87, PANEL);
        for (int x = 71; x < 159; x += 7) g.fill(x, 83, x + 3, 85, FRAME);
    }

    private final ItemStack sample;
    private final ItemStack output;
    private final int units;
    private final int work;
    private int reach = -1;
    private Component cycle = Component.empty(), throughput = Component.empty(), length = Component.empty();

    KittingPlate(MachineRecipe recipe) {
        super(recipe, new Modes(label("near"), label("far")), new Track(8, 116, 188));
        var shape = recipe.inputs().stream().filter(s -> s.count() != 0).findFirst().orElseThrow();
        sample = new ItemStack(shape.alternatives().getFirst());
        var result = recipe.outputs().getFirst();
        output = new ItemStack(result.alternatives().getFirst());
        units = result.count();
        int mask = 0;
        for (int i = 0; i < 9; i++) if (precut(recipe.inputs().get(i))) mask |= 1 << i;
        work = mask;
        refresh();
    }

    private int distance() { return upgraded() ? preview().setting(0, DEFAULT) : 0; }
    private int ticks() { return BASE + pickupTicks(distance()); }

    private void refresh() {
        if (reach == distance()) return;
        reach = distance();
        int ticks = ticks();
        preview().cycleTicks(ticks, now());
        cycle = Component.literal(EngineeringUnits.duration(ticks / 20.0));
        throughput = Component.literal(ProcessStats.Rate.at(ticks, 100).items(units));
        length = label("span", reach);
    }

    @Override void selectUpgrade(boolean far) {
        super.selectUpgrade(far);
        refresh();
    }

    @Override int keyAt(double x, double y) {
        if (!upgraded() || y < 92 || y >= 109) return -1;
        return x >= 67 && x < 81 ? 0 : x >= 111 && x < 125 ? 1 : -1;
    }

    @Override void pressKey(int key) {
        preview().settingAt(0, Math.clamp(distance() + (key == 1 ? 1 : -1), 1, 20));
        refresh();
    }

    @Override Component stage(double phase) {
        double age = phase * ticks() - pickupTicks(distance());
        return label(age < 0 ? "pickup" : age < BASE * .4 ? "clamp" : age < BASE * .76 ? "press" : "release");
    }

    @Override void describeMode(ITooltipBuilder tip, boolean far, Ratings readings) {
        tip.add(label(far ? "route" : "adjacent"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (x >= 104 && y < 42) tip.add(label("power", PEAK, COST));
        else if (x >= 125 && y >= 75) {
            tip.add(label("rate", units, cycle, throughput));
            tip.add(label("buffer"));
        } else if (upgraded() && x >= 67 && y >= 90) tip.add(label("route"));
        else if (x >= 66 && y < 90) tip.add(label("program"));
        else if (x < 66 && y >= 45) tip.add(label("stock"));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        tip.add(stage(phase));
    }

    private static void badge(GuiGraphicsExtractor g, int x, int y, int width, Component text, int color) {
        g.fill(x, y, x + width, y + 17, INK);
        g.fill(x, y, x + 2, y + 17, color);
        text(g, text, x + width / 2 + 1, y + 4, width - 5, color);
    }

    private void key(GuiGraphicsExtractor g, int x, int index) {
        boolean minus = index == 0;
        int ink = (minus ? reach == 1 : reach == 20) ? FRAME : overKey(index) ? GOLD : PAPER;
        g.fill(x, 92, x + 14, 108, PANEL);
        g.fill(x + 3, 99, x + 11, 101, ink);
        if (!minus) g.fill(x + 6, 96, x + 8, 104, ink);
    }

    /// The same copper jaw seats the tool and the parts it can make.
    /// Leave the centre clear for JEI's real stack and count.
    private static void jaw(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x + 3, y - 2, x + 13, y - 1, COPPER);
        g.fill(x + 5, y - 2, x + 11, y, BROWN);
        g.fill(x + 6, y - 2, x + 10, y + 1, GOLD);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        refresh();
        if (upgraded()) {
            rim(g, 65, 23, COPPER);
            rim(g, 85, 23, COPPER);
            if (work != 0) {
                jaw(g, 85, 23);
                for (int i = 0; i < 9; i++) if ((work & 1 << i) != 0) jaw(g, left(i), top(i));
            }
            key(g, 67, 0);
            text(g, length, 96, 96, 29, GOLD);
            key(g, 111, 1);
        } else {
            text(g, label("near"), 95, 96, 55, SILVER);
            g.fill(64, 30, 96, 31, FRAME);
            g.fill(68, 29, 71, 32, COPPER);
            g.fill(88, 29, 91, 32, COPPER);
        }
        badge(g, 106, 23, 45, PEAK, GOLD);
        badge(g, 153, 23, 48, COST, PAPER);
        double travel = pickupTicks(reach);
        double age = frame.phase() * ticks();
        double run = Math.max(0, age - travel) / BASE;
        section(g, travel == 0 ? 1 : Math.min(1, age / travel), run);
        // The interval reads along the stock-to-output arrow. The discharge
        // rate sits directly beneath the warehouse, not in a footer.
        text(g, cycle, 145, 96, 34, PAPER);
        g.fill(128, 106, 161, 107, FRAME);
        g.fill(128, 106, 128 + Math.round(33 * frame.phase()), 107, MINT);
        for (int i = 0; i < 3; i++) g.fill(159 + i, 104 + i, 160 + i, 109 - i, MINT);
        text(g, throughput, 183, 79, 39, MINT);
        g.fill(8, 115, 196, 117, EDGE);
        int cursor = 8 + Math.round(188 * frame.phase());
        g.fill(8, 115, cursor, 117, COPPER);
        g.fill(cursor - 1, 113, cursor + 2, 119, GOLD);
    }

    private void section(GuiGraphicsExtractor g, double pickup, double run) {
        double from = Math.clamp((run - .05) / .36, 0, 1);
        int head = (int)Math.round(78 + 26 * pickup + 21 * from);
        int drop = (int)Math.round(8 * Math.max(0, Math.min(1, run / .10) - Math.clamp((run - .29) / .12, 0, 1)));
        int press = (int)Math.round(12 * Math.max(0, Math.min(1, (run - .44) / .14)
                - Math.clamp((run - .68) / .13, 0, 1)));
        int belt = 0xFF63828A;
        g.fill(69, 77, 160, 81, FRAME);
        g.fill(69, 77, 160, 78, STEEL);
        g.fill(72, 75, 90, 77, BROWN);
        g.fill(74, 73, 88, 75, COPPER);
        g.fill(75, 73, 87, 74, GOLD);
        for (int x = 138; x <= 158; x += 6) g.fill(x, 78, x + 3, 80, belt);
        g.fill(upgraded() ? 70 : 97, 48, 134, 52, FRAME);
        g.fill(upgraded() ? 70 : 97, 48, 134, 49, STEEL);
        if (run < .44) {
            g.fill(head - 5, 49, head + 6, 54, COPPER);
            g.fill(head - 4, 49, head + 5, 50, GOLD);
            g.fill(head - 2, 54, head + 3, 59 + drop, STEEL);
            g.fill(head - 8, 58 + drop, head + 9, 60 + drop, BROWN);
            g.fill(head - 8, 59 + drop, head - 6, 66 + drop, GOLD);
            g.fill(head + 7, 59 + drop, head + 9, 66 + drop, GOLD);
            g.item(sample, head - 7, 58 + drop);
        }
        g.fill(128, 51, 132, 60 + press, STEEL);
        g.fill(121, 56 + press, 139, 61 + press, COPPER);
        g.fill(121, 56 + press, 139, 57 + press, GOLD);
        g.fill(120, 61 + press, 140, 63 + press, FRAME);
        g.fill(134, 48, 145, 54, FRAME);
        g.fill(117, 48, 143, 52, COPPER);
        g.fill(118, 48, 142, 49, GOLD);
        g.fill(125, 48, 135, 53, FRAME);
        g.fill(127, 49, 133, 51, press > 6 ? MINT : STEEL);
        if (run >= .44 && run < .78) {
            g.fill(122, 73, 138, 77, COPPER);
            g.fill(122, 73, 138, 74, PAPER);
        } else if (run >= .78) {
            int shift = (int) Math.round(23 * Math.clamp((run - .78) / .22, 0, 1));
            g.item(output, 122 + shift, 61);
        }
    }

    static final class Mark implements IDrawable {
        @Override public int getWidth() { return 16; }
        @Override public int getHeight() { return 16; }
        @Override public void draw(GuiGraphicsExtractor g, int x, int y) {
            g.fill(x + 1, y + 2, x + 15, y + 5, COPPER);
            g.fill(x + 1, y + 2, x + 15, y + 3, GOLD);
            g.fill(x + 7, y + 5, x + 9, y + 9, SILVER);
            g.fill(x + 4, y + 8, x + 12, y + 10, GOLD);
            g.fill(x + 4, y + 10, x + 6, y + 12, COPPER);
            g.fill(x + 10, y + 10, x + 12, y + 12, COPPER);
            g.fill(x + 7, y + 11, x + 9, y + 14, MINT);
        }
    }
}
