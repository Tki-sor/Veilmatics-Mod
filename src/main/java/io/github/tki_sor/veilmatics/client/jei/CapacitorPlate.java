package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CAPACITOR_BANK_ITEM;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_ACCUMULATOR_ITEM;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.Electrical.*;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.server.CapacitorBankBlock;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.Arrays;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/// Draw a footprint on the copper bus. A gap strands the cabinets behind it:
/// those still cost materials but cannot add a second of backup. The plot
/// is the clock: either scrub the rising inlet or follow the falling load.
final class CapacitorPlate extends ProcessPlate {
    private static final int X = 35, Y = 29, STEP = 19, WIDTH = 4, CELLS = WIDTH * WIDTH;
    private static final int PORT = WIDTH, SHAPE = 0x230, LIGHT = 2_000;
    private static final int RIM = 0xff42636c, DARK = 0xff1b3440, COPPER = 0xffab6a46;
    private static final int GRAPH = 121, SPAN = 74, FLOOR = 79, RISE = 32;
    private static final String CABINETS = "veilmatics:capacitors";
    private static final Component INLET = power(CHARGE_W), UNIT = energy(ACCUMULATOR_J);
    private static final Component DRAW = say("shape"), OPEN = say("open");
    private static final Scrubber PLOT = new Scrubber() {
        @Override public boolean contains(double x, double y) {
            return x >= GRAPH - 2 && x <= GRAPH + SPAN + 2 && y >= FLOOR - RISE - 3 && y <= FLOOR + 3;
        }
        @Override public double fraction(double x, double y) { return Math.clamp((x - GRAPH) / SPAN, 0, 1); }
    };

    private final int[] distance = new int[CELLS], queue = new int[CELLS];
    private int layout = -1, connected, size, displayed = -1, load, charge, total, previous = -1;
    private int hover = -1;
    private boolean adding;
    private Component stored = Component.empty(), full = stored, draw = stored, delivery = stored;

    private static Component say(String key, Object... args) { return MachineRecipe.text("capacitor." + key, args); }
    private static Component power(int w) { return Component.literal(EngineeringUnits.power(w)); }
    private static Component energy(int j) { return Component.literal(EngineeringUnits.energy(j)); }
    private static Component time(int seconds) { return Component.literal(EngineeringUnits.duration(seconds)); }

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.POWER_GRID, "capacitor", "capacitor.title", List.of(),
                List.of(stack(Port.LEFT, POWER_ACCUMULATOR_ITEM.get(), 1),
                        stack(Port.RIGHT, CAPACITOR_BANK_ITEM.get(), Integer.bitCount(SHAPE))),
                List.of(), ProcessStats.unpowered(period(LIGHT)), say("bridge"), say("limit", CapacitorBankBlock.LIMIT));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        ProcessIndicators.retained(b, recipe.kept().getFirst(), 8, 49, say("box", UNIT));
        ProcessIndicators.stack(b, RecipeIngredientRole.CRAFTING_STATION, recipe.kept().getLast(), 8, 85,
                say("each", UNIT)).setSlotName(CABINETS);
    }

    private static int period(int w) {
        int j = (1 + Integer.bitCount(SHAPE)) * ACCUMULATOR_J;
        return (j / CHARGE_W + j / w) * TICKS_PER_SECOND;
    }

    CapacitorPlate(MachineRecipe recipe) {
        super(recipe, new Modes(power(LIGHT), power(DISCHARGE_W)), PLOT, period(DISCHARGE_W));
    }

    @Override boolean adjustable(IRecipeSlotDrawable slot) { return CABINETS.equals(slot.getSlotName().orElse("")); }
    @Override boolean visible(IRecipeSlotDrawable slot) { return shape() != 0; }

    @Override void displayOrder(IRecipeSlotDrawable slot) {
        int placed = Integer.bitCount(shape());
        if (placed == displayed) return;
        slot.clearDisplayOverrides();
        slot.createDisplayOverrides().add(new ItemStack(CAPACITOR_BANK_ITEM.get(), placed));
        displayed = placed;
    }

    private int shape() { return preview().setting(0, SHAPE); }
    private static boolean flag(int bits, int i) { return (bits & (1 << i)) != 0; }

    private void connect(int i) {
        if (!flag(layout, i) || distance[i] != 0) return;
        queue[connected++] = i;
        distance[i] = connected;
    }

    private void sync() {
        int bits = shape(), target = upgraded() ? DISCHARGE_W : LIGHT;
        if (layout == bits && load == target) return;
        layout = bits;
        load = target;
        Arrays.fill(distance, 0);
        connected = 0;
        connect(PORT);
        for (int i = 0; i < connected; i++) {
            int p = queue[i];
            if (p >= WIDTH) connect(p - WIDTH);
            if (p < CELLS - WIDTH) connect(p + WIDTH);
            if (p % WIDTH > 0) connect(p - 1);
            if (p % WIDTH + 1 < WIDTH) connect(p + 1);
        }
        size = (connected + 1) * ACCUMULATOR_J;
        charge = size / CHARGE_W;
        total = charge + size / load;
        full = time(charge);
        draw = power(load);
        delivery = time(total - charge);
        previous = -1;
        // Always display real elapsed seconds; only the drawing runs at 8×.
        preview().cycleTicks(total * TICKS_PER_SECOND / 8, now());
    }

    private static int cell(double x, double y) {
        if (x < X || x >= X + WIDTH * STEP || y < Y || y >= Y + WIDTH * STEP) return -1;
        return ((int) y - Y) / STEP * WIDTH + ((int) x - X) / STEP;
    }

    @Override boolean regulator(double x, double y) {
        hover = cell(x, y);
        return hover >= 0;
    }

    @Override void beginAdjust(double x, double y) {
        int i = cell(x, y);
        if (i < 0) return;
        adding = !flag(shape(), i);
        adjust(x, y);
    }

    @Override void adjust(double x, double y) {
        int i = cell(x, y);
        if (i < 0 || flag(shape(), i) == adding) return;
        preview().settingAt(0, shape() ^ (1 << i));
        sync();
    }

    private int stored(double phase) {
        int unit = TICKS_PER_SECOND / PowerWindow.TICKS;
        int beat = (int) (unit * phase * total);
        return Math.min(beat * CHARGE_W, (unit * total - beat) * load) / unit;
    }

    @Override Component stage(double phase) { return energy(stored(phase)); }
    @Override Component inspectionLabel(double phase) {
        return Component.literal(EngineeringUnits.duration(Math.round(total * 2 * phase) * .5));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        tip.add(phase * total < charge ? say("charging", INLET) : say("running", draw));
    }

    @Override void describeMode(ITooltipBuilder tip, boolean high, Ratings readings) {
        int watts = high ? DISCHARGE_W : LIGHT;
        tip.add(say("supply", power(watts), time(size / watts)));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int i = cell(x, y);
        if (i >= 0) {
            if (flag(layout, i) && distance[i] == 0) tip.add(say("gap"));
            tip.add(say("edit", UNIT));
            tip.add(say("limit", CapacitorBankBlock.LIMIT));
        } else {
            tip.add(say("fill", INLET, full));
            tip.add(say("supply", draw, delivery));
        }
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff12232b);
        g.fill(5, 46, 27, 68, RIM);
        g.fill(6, 47, 26, 67, INK);
        g.fill(5, 82, 27, 104, RIM);
        g.fill(6, 83, 26, 103, INK);
        g.fill(X - 2, Y - 2, X + 4 * STEP + 2, Y + 4 * STEP + 2, INK);
        g.fill(117, 26, 199, 84, RIM);
        g.fill(118, 27, 198, 83, INK);
        for (int y = FLOOR; y >= FLOOR - RISE; y -= 8) g.fill(GRAPH, y, GRAPH + SPAN, y + 1, DARK);
    }

    private void cabinet(GuiGraphicsExtractor g, int i, int x, int y, int storedJ) {
        if (!flag(layout, i)) {
            g.fill(x + 1, y + 1, x + 18, y + 18, hover == i && overRegulator() ? RIM : DARK);
            int mark = hover == i && overRegulator() ? PAPER : i == PORT ? COPPER : RIM;
            g.fill(x + 7, y + 9, x + 12, y + 10, mark);
            g.fill(x + 9, y + 7, x + 10, y + 12, mark);
            return;
        }
        int n = distance[i];
        int lug = n == 0 ? RIM : COPPER;
        if (i % WIDTH != 0 && flag(layout, i - 1)) g.fill(x - 2, y + 7, x + 2, y + 12, lug);
        if (i >= WIDTH && flag(layout, i - WIDTH)) g.fill(x + 7, y - 2, x + 12, y + 2, lug);
        g.fill(x + 1, y + 1, x + 18, y + 18, hover == i && overRegulator() ? PAPER : n == 0 ? COPPER : RIM);
        g.fill(x + 2, y + 2, x + 17, y + 17, INK);
        g.fill(x + 3, y + 3, x + 5, y + 16, lug);
        g.fill(x + 14, y + 3, x + 16, y + 16, lug);
        int charge = n == 0 ? 0 : Math.clamp(storedJ - n * ACCUMULATOR_J, 0, ACCUMULATOR_J);
        for (int plate = 0; plate < 4; plate++) {
            int h = y + 13 - 3 * plate;
            int stripe = charge - 2 * plate * STORAGE_STEP_J;
            g.fill(x + 6, h, x + 13, h + 2, stripe >= 2 * STORAGE_STEP_J ? MINT : DARK);
            if (stripe > 0 && stripe < 2 * STORAGE_STEP_J) g.fill(x + 6, h, x + 9, h + 2, MINT);
        }
        if (n == 0) g.fill(x + 6, y + 9, x + 13, y + 11, GOLD);
    }

    private void chart(GuiGraphicsExtractor g, double phase, int level) {
        int split = SPAN * charge / total;
        int head = (int) Math.round(phase * SPAN);
        int py = FLOOR - RISE * level / size;
        int previous = FLOOR;
        for (int u = 0; u <= SPAN; u++) {
            int x = GRAPH + u;
            int y = FLOOR - (u < split ? u * RISE / split : (SPAN-u) * RISE / (SPAN-split));
            int ink = u <= head ? (u <= split ? MINT : GOLD) : RIM;
            g.fill(x, Math.min(y, previous), x + 1, Math.max(y, previous) + 1, ink);
            previous = y;
        }
        int x = GRAPH + head;
        if (py + 1 < FLOOR) g.fill(x, py + 1, x + 1, FLOOR, SILVER);
        g.fill(x - 1, py - 1, x + 2, py + 2, PAPER);
        g.fill(x - 2, FLOOR + 1, x + 3, FLOOR + 3, GOLD);
    }

    private static void row(GuiGraphicsExtractor g, int y, Component watts, Component duration, int ink, boolean up) {
        g.fill(123, y, 124, y + 8, ink);
        int peak = up ? y : y + 7;
        for (int i = 1; i <= 2; i++) {
            int r = up ? peak + i : peak - i;
            g.fill(123-i, r, 124+i, r+1, ink);
        }
        text(g, watts, 140, y, 28, ink);
        text(g, duration, 178, y, 36, PAPER);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        sync();
        int j = stored(frame.phase());
        if (j != previous) {
            stored = say("energy", j / 1000, size / 1000);
            previous = j;
        }
        for (int i = 0; i < CELLS; i++) cabinet(g, i, X + (i % WIDTH) * STEP, Y + i / WIDTH * STEP, j);
        g.fill(27, 55, X + 1, 60, COPPER);
        g.fill(27, 55, X + 1, 56, GOLD);
        g.fill(5, 36, 27, 42, INK);
        int head = 20 * Math.min(j, ACCUMULATOR_J) / ACCUMULATOR_J;
        if (head > 0) g.fill(6, 37, 6 + head, 41, MINT);
        boolean islands = Integer.bitCount(layout) > connected;
        text(g, islands ? OPEN : DRAW, 73, 109, 82, islands ? GOLD : SILVER);
        text(g, stored, 158, 31, 74, PAPER);
        chart(g, frame.phase(), j);
        row(g, 89, INLET, full, MINT, true);
        row(g, 104, draw, delivery, GOLD, false);
    }
}
