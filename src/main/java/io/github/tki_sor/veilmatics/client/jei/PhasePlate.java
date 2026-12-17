package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.research.ResearchView.SAMPLE_J;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.server.AnalyzerEntity;
import io.github.tki_sor.veilmatics.server.PhaseLensBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Side elevation of one station. Isolate either input without losing the
/// specimen or changing the joules it takes to read it. No world mutations.
final class PhasePlate extends ProcessPlate {
    private static final int MOON = 1, GRID = 2, BOTH = MOON | GRID;
    private static final int TOTAL_W = PhaseLensBlock.WATTS + AnalyzerEntity.RATED_W;
    private static final int PERIOD = SAMPLE_J * Electrical.TICKS_PER_SECOND / TOTAL_W;
    private static final int RIM = 0xff44616a, CU = 0xffad714c, WELL = 0xff1c3640;
    private static final int U = 158, V = 55, RADIUS = 29, MARKS = 40;
    private static final int[] X = new int[MARKS], Y = new int[MARKS];
    private static final Component[] POWER = new Component[4], TIME = new Component[4];
    private static final Component ENERGY = Component.literal(EngineeringUnits.energy(SAMPLE_J));

    static {
        for (int i = 0; i < MARKS; i++) {
            double a = Math.TAU * i / MARKS;
            X[i] = U + (int)Math.round(RADIUS * Math.sin(a));
            Y[i] = V - (int)Math.round(RADIUS * Math.cos(a));
        }
        for (int mask = 0; mask <= BOTH; mask++) {
            int power = watts(mask);
            POWER[mask] = Component.literal(EngineeringUnits.power(power));
            TIME[mask] = power == 0 ? say("off") : Component.literal(EngineeringUnits.duration((double)SAMPLE_J / power));
        }
    }

    private static int watts(int mask) {
        return ((mask & MOON) != 0 ? PhaseLensBlock.WATTS : 0)
                + ((mask & GRID) != 0 ? AnalyzerEntity.RATED_W : 0);
    }

    private static Component say(String id, Object... values) {
        return MachineRecipe.text("phase." + id, values);
    }

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.LUNAR, "phase_lens", "phase.title",
                List.of(stack(Port.FRONT, IRON_PLATE.get(), 1)),
                List.of(stack(Port.TOP, PHASE_LENS_ITEM.get(), 1), stack(Port.BOTTOM, INDUSTRIAL_ANALYZER_ITEM.get(), 1),
                        stack(Port.LEFT, MOON_CELL_GENERATOR_ITEM.get(), 1), stack(Port.REAR, POWER_CABLE_ITEM.get(), 1)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN, SAMPLE_J, PERIOD, 0),
                say("lens"), say("moon"), say("test"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        retained(builder, recipe.kept().get(0), 82, 31, say("lens"));
        retained(builder, recipe.kept().get(1), 82, 85, say("lab"));
        retained(builder, recipe.kept().get(2), 56, 31, say("moon"));
        retained(builder, recipe.kept().get(3), 37, 85, say("grid"));
        ProcessIndicators.stack(builder, INPUT, recipe.inputs().getFirst(), 178, 92, say("sample"));
    }

    PhasePlate(MachineRecipe recipe) {
        super(recipe, null, new Dial(U, V, RADIUS + 3));
    }

    private int inputs() { return preview().setting(0, BOTH); }

    @Override int keyAt(double x, double y) {
        if (x < 3 || x >= 32) return -1;
        if (Math.abs(y - 39) <= 13) return MOON;
        return Math.abs(y - 93) <= 13 ? GRID : -1;
    }

    @Override void pressKey(int key) {
        int mask = inputs() ^ key;
        preview().settingAt(0, mask);
        preview().load(100 * watts(mask) / TOTAL_W, now());
    }

    @Override Component stage(double phase) {
        return Component.literal(EngineeringUnits.energy(phase * SAMPLE_J));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        tip.add(say("cost", ENERGY));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (key > 0) {
            tip.add(say((inputs() & key) == 0 ? "connect" : "disconnect", say(key == GRID ? "line" : "cell")));
            tip.add(say(key == GRID ? "grid" : "moon"));
        } else if (x > 105) {
            tip.add(say("sample"));
            tip.add(say("cost", ENERGY));
        } else {
            tip.add(say("lens"));
            tip.add(say("test"));
        }
    }

    private static void socket(GuiGraphicsExtractor g, int x, int y, int rim) {
        g.fill(x-11, y-11, x+11, y+11, rim);
        g.fill(x-10, y-10, x+10, y+10, INK);
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff12232b);
        g.fill(52, 24, 105, 54, WELL);
        g.fill(52, 53, 105, 55, RIM);
        g.fill(73, 80, 107, 108, WELL);
        g.fill(71, 108, 109, 111, RIM);
        g.fill(34, 112, 111, 114, INK);
        socket(g, 90, 39, CU);
        socket(g, 90, 93, RIM);
        socket(g, 64, 39, RIM);
        socket(g, 45, 93, CU);
        socket(g, 186, 100, CU);
        g.fill(84, 55, 96, 82, INK);
        g.fill(107, 96, 175, 104, INK);
        for (int x = 110; x < 175; x += 5) g.fill(x, 97, x+2, 103, WELL);
    }

    private void breaker(GuiGraphicsExtractor g, int key, int y, int first, int next) {
        boolean on = (inputs() & key) != 0;
        int wire = on ? key == MOON ? MINT : GOLD : RIM;
        int edge = overKey(key) ? PAPER : wire;
        g.fill(29, y-1, first, y+1, wire);
        g.fill(first+22, y-2, next, y+2, RIM);
        g.fill(first+22, y-1, next, y+1, wire);
        g.fill(5, y-7, 30, y+7, edge);
        g.fill(6, y-6, 29, y+6, INK);
        int lever = on ? 18 : 7;
        g.fill(lever, y-5, lever+10, y+5, wire);
        g.fill(lever+4, y-3, lever+6, y+3, INK);
        if (on) g.fill(11, y-2, 13, y+2, edge);
        else g.fill(21, y-1, 25, y+1, edge);
        text(g, POWER[on ? key : 0], 24, y+10, 40, on ? wire : SILVER);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        breaker(g, MOON, 39, 53, 79);
        breaker(g, GRID, 93, 34, 79);
        int mask = inputs();
        float phase = frame.phase();
        if ((mask & MOON) != 0) {
            g.fill(88, 55, 92, 82, 0xff256865);
            int a = 55 + Math.round(phase * 21);
            g.fill(89, a, 91, a+6, MINT);
            g.fill(87, a+2, 93, a+4, MINT);
        }
        for (int i = 0; i < MARKS; i++) {
            int color = i < phase * MARKS ? MINT : RIM;
            g.fill(X[i]-1, Y[i]-1, X[i]+2, Y[i]+2, color);
        }
        int needle = Math.min(MARKS - 1, Math.round(phase * MARKS));
        g.fill(X[needle]-2, Y[needle]-2, X[needle]+3, Y[needle]+3, GOLD);
        text(g, POWER[mask], U, V-16, 39, mask == 0 ? SILVER : MINT);
        text(g, ENERGY, U, V-4, 46, PAPER);
        text(g, TIME[mask], U, V+8, 39, GOLD);
        int stop = 170 - Math.round(phase * 61);
        g.fill(stop, 99, 173, 101, GOLD);
        g.fill(stop, 95, stop+2, 105, GOLD);
        for (int i = 0; i < 4; i++) g.fill(stop+i, 99-i, stop+i+1, 101+i, GOLD);
    }
}
