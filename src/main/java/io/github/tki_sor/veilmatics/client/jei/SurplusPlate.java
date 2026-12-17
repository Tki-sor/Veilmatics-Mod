package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.Electrical.TICKS_PER_SECOND;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.HeadDrop;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.SolarArc;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/// The fork has a moving copper knife. Drag it to put production ahead of
/// charging. A real 4 kJ pulse ends on a window boundary, not halfway through
/// one, so a 750 W spare feed takes 44 seconds rather than 42.67.
final class SurplusPlate extends ProcessPlate {
    private static final int X = 38, SPAN = 128, SLOTS = 4;
    private static final int RIM = 0xff496773, PLATE = 0xff1b3440, WINDING = 0xff965b36;
    private static final int J_PER_TAP = MoonCycle.PULSE_J * PowerWindow.TICKS / MoonCycle.RESONANCE_TICKS;
    private static final int[] GENERATION = {SolarArc.MAX_W, Electrical.windWatts(false, true), HeadDrop.RATED_W};
    private static final Component[] BADGES = new Component[GENERATION.length];
    private static final Trial[][] TABLE = new Trial[GENERATION.length][SLOTS + 1];
    private static final Component WAIT = say("wait"), LOAD = say("load"), CELL = say("charge");
    private static final Component COST = Component.literal(EngineeringUnits.energy(MoonCycle.resonanceJ()));
    private final ItemStack[] sources = {SUNWELL_ITEM.get().getDefaultInstance(), RIDGE_TURBINE_ITEM.get().getDefaultInstance(),
            HEAD_RUNNER_ITEM.get().getDefaultInstance()};
    private final ItemStack machine = ELECTROLYSIS_CELL_ITEM.get().getDefaultInstance();

    private record Trial(int ticks, int sections, Component line, Component charge, Component time) {}

    static {
        for (int i = 0; i < GENERATION.length; i++) {
            int budget = GENERATION[i] * PowerWindow.TICKS / TICKS_PER_SECOND;
            BADGES[i] = watts(GENERATION[i]);
            for (int index = 0; index <= SLOTS; index++) {
                int used = budget * index / SLOTS;
                var wire = new PowerWindow();
                if (used > 0) wire.record(0, 1, used, used, used, 0);
                int spare = wire.available(0, 2, J_PER_TAP, budget, -1);
                int ticks = spare == 0 ? 0 : Math.ceilDiv(MoonCycle.PULSE_J, spare) * PowerWindow.TICKS
                        * (MoonCycle.resonanceJ() / MoonCycle.PULSE_J);
                int power = spare * TICKS_PER_SECOND / PowerWindow.TICKS;
                TABLE[i][index] = new Trial(ticks, spare * SPAN / budget,
                        watts(used * TICKS_PER_SECOND / PowerWindow.TICKS), watts(power),
                        ticks == 0 ? WAIT : Component.literal(EngineeringUnits.duration((double) ticks / TICKS_PER_SECOND)));
            }
        }
    }

    private static Component watts(int value) { return Component.literal(EngineeringUnits.power(value)); }
    private static Component say(String key, Object... args) { return MachineRecipe.text("surplus." + key, args); }

    SurplusPlate(MachineRecipe card) { super(card, null, new Track(56, 111, 92)); }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe card, long bucket) {
        retained(b, card.kept().getFirst(), 175, 53, card.conditions().getFirst());
        stack(b, INPUT, card.inputs().getFirst(), 13, 89);
        stack(b, OUTPUT, card.outputs().getFirst(), 175, 89);
    }

    private int source() { return preview().setting(0, 0); }
    private int share() { return preview().setting(1, 2); }
    private Trial trial() { return TABLE[source()][share()]; }

    private void route(int tap, int load) {
        if (tap == source() && load == share()) return;
        preview().settingAt(0, tap);
        preview().settingAt(1, load);
        int ticks = trial().ticks;
        if (ticks == 0) preview().load(0, now());
        else preview().cycleTicks(ticks, now());
    }

    @Override int keyAt(double x, double y) {
        int which = (int) ((x - 6) / 65);
        return which >= 0 && which < sources.length && inside(x, y, 6 + 65 * which, 23, 62, 20) ? which : -1;
    }

    @Override void pressKey(int key) { route(key, share()); }
    @Override boolean regulator(double x, double y) { return inside(x, y, X - 4, 48, SPAN + 8, 28); }
    @Override void adjust(double x, double y) { route(source(), (int) Math.round(Math.clamp((x - X) / SPAN, 0, 1) * SLOTS)); }
    @Override String step(double phase) { return "moon_fill"; }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff12232b);
        for (int y = 50; y <= 86; y += 36) for (int x = 10; x <= 172; x += 162) {
            g.fill(x, y, x + 22, y + 22, RIM);
            g.fill(x + 1, y + 1, x + 21, y + 21, INK);
        }
        g.fill(35, 78, 169, 79, RIM);
        g.fill(55, 109, 149, 115, INK);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        for (int i = 0; i < sources.length; i++) {
            int x = 6 + 65 * i;
            boolean active = source() == i;
            g.fill(x, 23, x + 62, 43, active ? 0xff214949 : overKey(i) ? RIM : PLATE);
            g.fill(x + 1, 42, x + 61, 43, active ? MINT : RIM);
            g.item(sources[i], x + 2, 25);
            text(g, BADGES[i], x + 40, 29, 39, active ? MINT : SILVER);
        }
        var pay = trial();
        g.item(machine, 13, 53);
        text(g, LOAD, 68, 47, 56, GOLD);
        text(g, CELL, 136, 47, 56, MINT);
        int pin = X + SPAN * share() / SLOTS;
        g.fill(X, 57, X + SPAN, 66, INK);
        g.fill(X, 59, X + SPAN, 64, RIM);
        if (pin > X) g.fill(X, 59, pin, 64, GOLD);
        if (pay.sections > 0) g.fill(pin, 59, pin + pay.sections, 64, MINT);
        for (int i = 0; i <= SLOTS; i++) {
            int x = X + SPAN * i / SLOTS;
            g.fill(x, 59, x + 1, 64, INK);
        }
        int cap = overRegulator() || adjusting() ? PAPER : GOLD;
        g.fill(pin - 2, 56, pin + 3, 67, INK);
        g.fill(pin - 1, 57, pin + 2, 66, WINDING);
        g.fill(pin - 1, 57, pin + 2, 60, cap);
        g.fill(pin, 61, pin + 1, 65, cap);
        text(g, pay.line, 68, 68, 55, PAPER);
        text(g, pay.charge, 136, 68, 55, stalled() ? SILVER : MINT);
        text(g, COST, 55, 93, 40, GOLD);
        text(g, pay.time, 149, 93, 40, stalled() ? SILVER : PAPER);
        int cells = MoonCycle.resonanceJ() / MoonCycle.PULSE_J;
        float filled = frame.phase() * cells;
        g.fill(76, 87, 127, 105, RIM);
        g.fill(77, 88, 126, 104, INK);
        g.fill(127, 92, 130, 100, GOLD);
        for (int i = 0; i < cells; i++) {
            int x = 78 + 6 * i;
            g.fill(x, 89, x + 5, 103, PLATE);
            int h = Math.round(14 * Math.clamp(filled - i, 0f, 1f));
            if (h > 0) {
                g.fill(x, 103 - h, x + 5, 103, stalled() ? RIM : MINT);
                g.fill(x + 1, 103 - h, x + 4, 104 - h, PAPER);
            }
        }
        rail(g, 56, 111, 92, frame.phase(), MINT);
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int tap = keyAt(x, y);
        if (tap >= 0) tip.add(say("source", sources[tap].getHoverName(), BADGES[tap]));
        else if (regulator(x, y)) {
            tip.add(say("split", trial().line, trial().charge));
            tip.add(say("drag"));
        } else if (inside(x, y, 34, 82, 136, 25))
            tip.add(stalled() ? say("priority") : say("time", COST, trial().time));
    }
}
