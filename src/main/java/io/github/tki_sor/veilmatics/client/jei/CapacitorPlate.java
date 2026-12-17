package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CAPACITOR_BANK_ITEM;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CAPACITOR_TAP_ITEM;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_ACCUMULATOR_ITEM;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.Electrical.*;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.server.CapacitorBankBlock;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.CapacitorRun;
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
    private static final int X = 35, Y = 29, STEP = 19, WIDTH = CapacitorRun.WIDTH, CELLS = WIDTH * WIDTH;
    private static final int PORT = CapacitorRun.PORT, SHAPE = 0x230, TAP = 1, LIGHT = 2_000;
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

    private CapacitorRun run = new CapacitorRun(SHAPE, TAP, LIGHT);
    private CapacitorRun other = new CapacitorRun(SHAPE, TAP, DISCHARGE_W);
    private int layout = -1, displayed = -1, load = LIGHT, tap = TAP, contact = -1, previous = -1;
    private int hover = -1, pin = -1;
    private boolean adding, wiring;
    private Component stored = Component.empty(), full = stored, draw = stored, delivery = stored, split = stored, pairedTime = stored;

    private static Component say(String key, Object... args) { return MachineRecipe.text("capacitor." + key, args); }
    private static Component power(int w) { return Component.literal(EngineeringUnits.power(w)); }
    private static Component energy(int j) { return Component.literal(EngineeringUnits.energy(j)); }
    private static Component time(int seconds) { return Component.literal(EngineeringUnits.duration(seconds)); }

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.POWER_GRID, "capacitor", "capacitor.title", List.of(),
                List.of(stack(Port.LEFT, POWER_ACCUMULATOR_ITEM.get(), 1),
                        stack(Port.RIGHT, CAPACITOR_BANK_ITEM.get(), Integer.bitCount(SHAPE)),
                        stack(Port.TOP, CAPACITOR_TAP_ITEM.get(), 1)),
                List.of(), ProcessStats.unpowered(period(LIGHT)), say("bridge"), say("limit", CapacitorBankBlock.LIMIT));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        ProcessIndicators.retained(b, recipe.kept().getFirst(), 8, 49, say("box", UNIT));
        ProcessIndicators.retained(b, recipe.kept().getLast(), 8, 25, say("tap", power(DISCHARGE_W)));
        ProcessIndicators.stack(b, RecipeIngredientRole.CRAFTING_STATION, recipe.kept().get(1), 8, 85,
                say("each", UNIT)).setSlotName(CABINETS);
    }

    private static int period(int w) {
        return new CapacitorRun(SHAPE, TAP, w).seconds * TICKS_PER_SECOND;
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

    private void sync() {
        int bits = shape(), target = upgraded() ? DISCHARGE_W : LIGHT;
        int column = preview().setting(1, TAP + 1) - 1;
        if (layout == bits && load == target && tap == column) return;
        layout = bits;
        load = target;
        tap = column;
        contact = CapacitorRun.contact(bits, column);
        run = new CapacitorRun(bits, column, load);
        other = new CapacitorRun(bits, column, load == LIGHT ? DISCHARGE_W : LIGHT);
        full = time(run.fillSeconds);
        draw = power(load);
        delivery = time(run.seconds - run.fillSeconds);
        split = Component.literal("2×" + EngineeringUnits.power(load));
        pairedTime = time(run.dualSeconds);
        previous = -1;
        // Show real elapsed seconds; only the drawing runs at 8×.
        preview().cycleTicks(run.seconds * TICKS_PER_SECOND / 8, now());
    }

    private static int lug(double x, double y) {
        return x >= X && x < X + WIDTH * STEP && y >= 19 && y < Y ? ((int) x - X) / STEP : -1;
    }

    private static int cell(double x, double y) {
        if (x < X || x >= X + WIDTH * STEP || y < Y || y >= Y + WIDTH * STEP) return -1;
        return ((int) y - Y) / STEP * WIDTH + ((int) x - X) / STEP;
    }

    @Override boolean regulator(double x, double y) {
        hover = cell(x, y);
        pin = lug(x, y);
        return hover >= 0 || pin >= 0;
    }

    @Override void beginAdjust(double x, double y) {
        int column = lug(x, y);
        wiring = column >= 0;
        if (wiring) {
            preview().settingAt(1, tap == column ? 0 : column + 1);
            sync();
            return;
        }
        int i = cell(x, y);
        if (i < 0) return;
        adding = !flag(shape(), i);
        adjust(x, y);
    }

    @Override void adjust(double x, double y) {
        if (wiring) return;
        int i = cell(x, y);
        if (i < 0 || flag(shape(), i) == adding) return;
        preview().settingAt(0, shape() ^ (1 << i));
        sync();
    }

    @Override Component stage(double phase) { return energy(run.storedJ(run.beat(phase))); }
    @Override Component inspectionLabel(double phase) {
        return Component.literal(EngineeringUnits.duration(Math.round(run.seconds * 2 * phase) * .5));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        int beat = run.beat(phase);
        if (beat < 0) tip.add(say("charging", INLET));
        else if (run.feeding(beat)) tip.add(say("paired", draw, time(run.dualSeconds)));
        else tip.add(say("running", draw));
    }

    private static void supply(ITooltipBuilder tip, CapacitorRun plan, Component rating) {
        if (plan.dualSeconds > 0) {
            tip.add(say("paired", rating, time(plan.dualSeconds)));
            tip.add(say("reserve", time(plan.seconds - plan.fillSeconds - plan.dualSeconds)));
        } else tip.add(say("supply", rating, time(plan.seconds - plan.fillSeconds)));
    }

    @Override void describeMode(ITooltipBuilder tip, boolean high, Ratings readings) {
        int watts = high ? DISCHARGE_W : LIGHT;
        supply(tip, watts == load ? run : other, power(watts));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int i = cell(x, y), col = lug(x, y);
        if (col >= 0) {
            int target = CapacitorRun.contact(shape(), col);
            if (target < 0) tip.add(say("empty"));
            else if (!run.wired(target)) tip.add(say("gap"));
            tip.add(say(col == tap ? "release" : "attach"));
            if (col == tap && run.dualSeconds != 0) supply(tip, run, draw);
        } else if (i >= 0) {
            if (flag(layout, i) && !run.wired(i)) tip.add(say("gap"));
            if (i == contact) tip.add(say("tap", power(DISCHARGE_W)));
            tip.add(say("edit", UNIT));
            tip.add(say("limit", CapacitorBankBlock.LIMIT));
        } else {
            tip.add(say("fill", INLET, full));
            supply(tip, run, draw);
        }
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff12232b);
        g.fill(5, 22, 27, 44, RIM);
        g.fill(6, 23, 26, 43, INK);
        g.fill(5, 46, 27, 68, RIM);
        g.fill(6, 47, 26, 67, INK);
        g.fill(5, 82, 27, 104, RIM);
        g.fill(6, 83, 26, 103, INK);
        g.fill(X - 2, Y - 2, X + 4 * STEP + 2, Y + 4 * STEP + 2, INK);
        g.fill(117, 26, 199, 84, RIM);
        g.fill(118, 27, 198, 83, INK);
        for (int y = FLOOR; y >= FLOOR - RISE; y -= 8) g.fill(GRAPH, y, GRAPH + SPAN, y + 1, DARK);
    }

    private void cabinet(GuiGraphicsExtractor g, int i, int x, int y, int beat) {
        if (!flag(layout, i)) {
            g.fill(x + 1, y + 1, x + 18, y + 18, hover == i && overRegulator() ? RIM : DARK);
            int mark = hover == i && overRegulator() ? PAPER : i == PORT ? COPPER : RIM;
            g.fill(x + 7, y + 9, x + 12, y + 10, mark);
            g.fill(x + 9, y + 7, x + 10, y + 12, mark);
            return;
        }
        boolean wired = run.wired(i);
        int lug = wired ? COPPER : RIM;
        if (i % WIDTH != 0 && flag(layout, i - 1)) g.fill(x - 2, y + 7, x + 2, y + 12, lug);
        if (i >= WIDTH && flag(layout, i - WIDTH)) g.fill(x + 7, y - 2, x + 12, y + 2, lug);
        g.fill(x + 1, y + 1, x + 18, y + 18, hover == i && overRegulator() ? PAPER : wired ? RIM : COPPER);
        g.fill(x + 2, y + 2, x + 17, y + 17, INK);
        g.fill(x + 3, y + 3, x + 5, y + 16, lug);
        g.fill(x + 14, y + 3, x + 16, y + 16, lug);
        int charge = run.bankJ(i, beat);
        for (int plate = 0; plate < 4; plate++) {
            int h = y + 13 - 3 * plate;
            int stripe = charge - 2 * plate * STORAGE_STEP_J;
            g.fill(x + 6, h, x + 13, h + 2, stripe >= 2 * STORAGE_STEP_J ? MINT : DARK);
            if (stripe > 0 && stripe < 2 * STORAGE_STEP_J) g.fill(x + 6, h, x + 9, h + 2, MINT);
        }
        if (!wired) g.fill(x + 6, y + 9, x + 13, y + 11, GOLD);
    }

    /// The copper shoes are movable. The vertical link ends at the first
    /// cabinet, including an isolated one. Empty columns draw no wire.
    private void feeders(GuiGraphicsExtractor g, int beat) {
        boolean on = run.feeding(beat);
        if (tap >= 0) {
            int x = X + tap * STEP + STEP / 2;
            int wire = on ? GOLD : run.dualSeconds > 0 ? COPPER : RIM;
            g.fill(27, 30, 31, 33, wire);
            g.fill(29, 20, 31, 31, wire);
            g.fill(31, 20, x + 1, 21, wire);
            if (contact >= 0) {
                int y = Y + (contact / WIDTH) * STEP;
                g.fill(x - 1, 21, x + 2, y + 2, INK);
                g.fill(x, 21, x + 1, y + 2, wire);
                g.fill(x - 3, y, x + 4, y + 3, wire);
                g.fill(x - 1, y + 1, x + 2, y + 2, INK);
            }
        }
        for (int i = 0; i < WIDTH; i++) {
            int x = X + i * STEP + STEP / 2;
            boolean installed = tap == i;
            int rim = pin == i && overRegulator() ? PAPER : installed ? GOLD : RIM;
            g.fill(x - 6, 22, x + 7, 28, rim);
            g.fill(x - 5, 23, x + 6, 27, INK);
            if (installed) {
                int v = run.dualSeconds == 0 ? GOLD : on ? MINT : COPPER;
                g.fill(x - 4, 24, x - 2, 26, v);
                g.fill(x + 3, 24, x + 5, 26, v);
                g.fill(x - 1, 23, x + 2, 27, v);
            } else g.fill(x - 2, 24, x + 3, 26, rim);
        }
        int reserve = 16 * run.heldJ(beat) / STORAGE_STEP_J;
        if (reserve > 0) g.fill(8, 41, 8 + reserve, 43, MINT);
    }

    private void chart(GuiGraphicsExtractor g, double phase, int level) {
        int split = SPAN * run.fillSeconds / run.seconds;
        int shoulder = SPAN * (run.fillSeconds + run.dualSeconds) / run.seconds;
        int head = (int) Math.round(phase * SPAN);
        int py = FLOOR - RISE * level / run.sizeJ;
        int previous = FLOOR;
        for (int u = 0; u <= SPAN; u++) {
            int x = GRAPH + u;
            int excess = Math.max(u * run.seconds - SPAN * run.fillSeconds, 0);
            int j = u <= split ? u * run.seconds * CHARGE_W
                    : run.sizeJ * SPAN - (excess + Math.min(excess, SPAN * run.dualSeconds)) * load;
            int y = FLOOR - j * RISE / (run.sizeJ * SPAN);
            int ink = u <= head ? (u <= split ? MINT : u <= shoulder ? GOLD : COPPER) : RIM;
            g.fill(x, Math.min(y, previous), x + 1, Math.max(y, previous) + 1, ink);
            previous = y;
        }
        if (run.dualSeconds > 0) {
            int y = FLOOR - RISE * ACCUMULATOR_J / run.sizeJ;
            g.fill(GRAPH + shoulder - 1, y - 1, GRAPH + shoulder + 2, y + 2, GOLD);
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
        int beat = run.beat(frame.phase()), j = run.storedJ(beat);
        if (j != previous) {
            stored = say("energy", j / 1000, run.sizeJ / 1000);
            previous = j;
        }
        for (int i = 0; i < CELLS; i++) cabinet(g, i, X + (i % WIDTH) * STEP, Y + i / WIDTH * STEP, beat);
        feeders(g, beat);
        g.fill(27, 55, X + 1, 60, COPPER);
        g.fill(27, 55, X + 1, 56, GOLD);
        g.fill(5, 71, 27, 77, INK);
        int head = 20 * run.boxJ(beat) / ACCUMULATOR_J;
        if (head > 0) g.fill(6, 72, 6 + head, 76, MINT);
        boolean islands = Integer.bitCount(layout) > run.banks;
        text(g, islands ? OPEN : DRAW, 73, 109, 82, islands ? GOLD : SILVER);
        text(g, stored, 158, 31, 74, PAPER);
        chart(g, frame.phase(), j);
        row(g, 89, INLET, full, MINT, true);
        boolean feeding = run.feeding(beat);
        row(g, 104, feeding ? split : draw, feeding ? pairedTime : delivery, GOLD, false);
    }
}
