package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.ImpulsePlate.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.ExhaustTurbineBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import io.github.tki_sor.veilmatics.simulation.Reflux;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// One firing on each live head. Isolate either feeder and the idle
/// boiler stops firing too: the center rotor has no fuel input of its own.
final class ExhaustPlate extends ProcessPlate {
    private static final int TICKS = Expansion.BATCH_J * Electrical.TICKS_PER_SECOND / Expansion.RATED_W;
    private static final int LEFT = 1, RIGHT = 2, RETURN = 3, EXPAND = 4, CONDENSE = 5;
    private static final int Y = 79;
    private static final Component[] POWER = new Component[(2*Expansion.RATED_W + ExhaustTurbineBlock.RATED_W)/1000+1];
    private static final Component PERIOD = Component.literal(EngineeringUnits.duration(Electrical.seconds(TICKS)));

    static {
        for (int i=0; i<POWER.length; i++) POWER[i] = Component.literal(EngineeringUnits.power(i*1000));
    }

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.STEAM_POWER, "exhaust", "exhaust.title", List.of(), List.of(
                stack(Port.LEFT, ContentRegistry.IMPULSE_TURBINE_ITEM.get(), 1),
                stack(Port.FRONT, ContentRegistry.EXHAUST_TURBINE_ITEM.get(), 1),
                stack(Port.RIGHT, ContentRegistry.IMPULSE_TURBINE_ITEM.get(), 1),
                stack(Port.TOP, ContentRegistry.FIN_BANK_ITEM.get(), 1)),
                List.of(), ProcessStats.unpowered(TICKS), text("exhaust.seat"), text("exhaust.cycle"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        var parts = recipe.kept();
        retained(builder, parts.get(0), 24, 44, text("exhaust.head"));
        retained(builder, parts.get(1), 94, 44, text("exhaust.bank"));
        retained(builder, parts.get(2), 164, 44, text("exhaust.head"));
        retained(builder, parts.get(3), 94, 23, text("exhaust.cap"));
    }

    ExhaustPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("exhaust.both"), text("exhaust.half")), new Dial(102, Y, 20), TICKS);
    }

    private int live() { return preview().setting(0, LEFT | RIGHT); }

    @Override int keyAt(double x, double y) {
        if (x>=5 && x<60 && y>=22 && y<39) return RETURN;
        if (y>=22 && y<39 && x>=145 && x<200) return EXPAND;
        if (x>=123 && x<151 && y>=95 && y<118) return CONDENSE;
        if (y<62 || y>=118) return -1;
        if (x>=10 && x<54) return LEFT;
        if (x>=150 && x<194) return RIGHT;
        return -1;
    }

    @Override void pressKey(int key) {
        if (key == RETURN) MachineBook.open(Machine.STEAM_POWER.recipeId("expansion"));
        else if (key == EXPAND) MachineBook.open(Machine.STEAM_POWER.recipeId("bank"));
        else if (key == CONDENSE) MachineBook.open(Machine.REFLUX.recipeId(RefluxPlate.name(1)));
        else if (key == LEFT || key == RIGHT) preview().settingAt(0, live() ^ key);
    }

    static void sheet(GuiGraphicsExtractor g, MachineRecipe recipe) {
        body(g);
        for (int x=32; x<=172; x+=70) {
            well(g, x-8, 44);
            g.fill(x-3, 59, x+3, 106, STEEL);
            g.fill(x-2, 60, x+2, 105, SHADE);
            g.fill(x-17, 102, x+17, 117, VOID);
        }
        well(g, 94, 23);
        for (int x : new int[]{48,120}) {
            g.fill(x-3, Y-4, x+39, Y+4, STEEL);
            g.fill(x-3, Y-2, x+39, Y+2, VOID);
        }
    }

    /// Each exhaust path points inward; the three electrical outlets
    /// leave separately, never through a fictitious 20 kW copper cable.
    private void stage(GuiGraphicsExtractor g, int side, float phase) {
        boolean left = side == LEFT;
        boolean live = (live() & side) != 0;
        int x = left ? 32 : 172;
        if (overKey(side)) disk(g, x, Y, 18, GOLD);
        impeller(g, x, Y, 16, live ? phase*3 : 0, live);
        if (live) {
            wisp(g, left ? 48 : 120, Y-1, 36, left ? phase*8%1 : 1-phase*8%1);
            g.fill(x-1, Y+16, x+1, 102, GOLD);
        }
        int arrow = left ? 79 : 125, step = left ? 1 : -1;
        for (int i=0; i<4; i++) {
            int u = arrow+step*i;
            g.fill(u, Y-4+i, u+1, Y+4-i, live ? GOLD : STEEL);
        }
        ProcessArt.text(g, POWER[live ? Expansion.RATED_W/1000 : 0], x, 105, 33, live ? GOLD : SILVER);
    }

    private int recoveredW() {
        return ExhaustTurbineBlock.RATED_W * Integer.bitCount(live()) / (upgraded() ? 4 : 2);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        stage(g, LEFT, frame.phase());
        stage(g, RIGHT, frame.phase());
        int bonus = recoveredW();
        int total = bonus + Integer.bitCount(live()) * Expansion.RATED_W;
        downcomer(g, frame.phase(), bonus > 0);
        impeller(g, 102, Y, 18, -frame.phase() * bonus / 1000.0, bonus>0);
        if (bonus>0) g.fill(101, Y+18, 103, 102, MINT);
        ProcessArt.text(g, POWER[bonus/1000], 102, 105, 33, bonus>0 ? MINT : SILVER);
        for (int i=0; i<2; i++) {
            int u = i==0 ? 68 : 116;
            int color = i==1 && upgraded() ? SHADE : WATER;
            for (int row=0; row<3; row++) g.fill(u, 27+row*4, u+20, 28+row*4, color);
            if (i==1 && upgraded()) g.fill(u+8, 24, u+12, 39, COPPER);
        }
        g.fill(5, 23, 59, 38, overKey(RETURN) ? FACE : INK);
        for (int i=0; i<5; i++) g.fill(10+i, 30-i, 11+i, 31+i, GOLD);
        ProcessArt.text(g, PERIOD, 36, 26, 37, PAPER);
        g.fill(145, 23, 199, 38, overKey(EXPAND) ? FACE : INK);
        ProcessArt.text(g, POWER[total/1000], 166, 26, 40, MINT);
        g.fill(187,30,196,31,GOLD);
        g.fill(191,26,192,35,GOLD);
    }

    /// A branch from the return wheel, not another boiler feed. The dot
    /// drains in eight steps, one for each paid admission during the firing.
    private void downcomer(GuiGraphicsExtractor g, float phase, boolean spinning) {
        g.fill(108,90,139,95,INK);
        g.fill(134,93,139,104,INK);
        int tint = spinning ? WATER : SHADE;
        g.fill(108,92,137,93,tint);
        g.fill(136,92,137,101,tint);
        if (spinning) {
            int d = (int)(phase * Expansion.ADMISSIONS % 1 * 26);
            g.fill(111+d,91,113+d,94,MINT);
        }
        g.fill(124,98,149,117,overKey(CONDENSE) ? WATER : STEEL);
        g.fill(125,99,148,116,overKey(CONDENSE) ? FACE : INK);
        for (int r=0; r<4; ++r) g.fill(133-r,102+r*2,134+r,105+r*2,tint);
        g.fill(131,111,136,112,tint);
        g.fill(132,112,135,113,tint);
        g.fill(132,108,133,110,spinning ? MINT : STEEL);
        for (int r=0; r<4; ++r) g.fill(140+r,104+r,141+r,111-r,overKey(CONDENSE) ? MINT : SILVER);
    }

    private String returned(int tiers) {
        int accepted = ExhaustTurbineBlock.RECOVERED_J / (upgraded() ? 2 : 1);
        int wet = ExhaustTurbineBlock.condensateMb(accepted);
        int perStroke = Reflux.capture(wet, tiers, 0);
        return EngineeringUnits.volume(perStroke * Expansion.ADMISSIONS * Integer.bitCount(live()));
    }

    @Override Component stage(double phase) {
        return Component.literal("+"+EngineeringUnits.energy(phase * Electrical.seconds(TICKS) * recoveredW()));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) { tip.add(text("exhaust.dial")); }

    @Override void describeMode(ITooltipBuilder tip, boolean half, Ratings ignored) {
        tip.add(text(half ? "exhaust.one" : "exhaust.clear"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (key == RETURN) tip.add(text("exhaust.cycle"));
        else if (key == CONDENSE) {
            tip.add(text("exhaust.condense", returned(1), returned(Reflux.TIERS)));
            tip.add(text("exhaust.tap"));
        }
        else if (key == EXPAND) { tip.add(text("bank.build")); tip.add(text("exhaust.lines")); }
        else if (key == LEFT || key == RIGHT) tip.add(text("exhaust.toggle"));
        else if (y<42 && x>=140) tip.add(text("exhaust.lines"));
        else if (y<42) tip.add(text("exhaust.cap"));
        else tip.add(text("exhaust.bank"));
    }
}
