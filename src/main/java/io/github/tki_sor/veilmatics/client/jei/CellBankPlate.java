package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.server.CellRackBlock;
import io.github.tki_sor.veilmatics.server.PhaseLensBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PhaseWheel;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// A dry run from dawn to the last joule. The empty changer faces east into
/// one generator: draw the near rack first, leave the cases in their seats,
/// and show the charge already in the generator separately from the racks.
final class CellBankPlate extends ProcessPlate {
    private static final int SEATS = PhaseWheel.SEATS, CELL = Electrical.CELL_BATCH_J;
    private static final int LOW = PhaseLensBlock.WATTS, HIGH = Electrical.CELL_W;
    private static final int RIM = 0xff425f67, DARK = 0xff1b3440, COPPER = 0xffa66442, MOON = 0xffcbbaff;
    private static final int HOLD = 0, LEFT = 8, RIGHT = 60, TRACK = 184;
    private static final int[] RACK = new int[SEATS + 1];
    private static final Component FREE = say("free"), HELD = say("held");
    private static final Component ENERGY = say("available"), CLOCK = say("time");
    private static final Component EACH = Component.literal(EngineeringUnits.energy(CELL));

    static {
        for (int i = 0; i < SEATS; i++) RACK[0] = PhaseWheel.place(RACK[0], i, true);
        for (int i = 1; i <= SEATS; i++) RACK[i] = PhaseWheel.transfer(RACK[i-1], 1, false);
    }

    private static Component say(String id, Object... args) {
        return MachineRecipe.text("cell_bank." + id, args);
    }

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.LUNAR, "cell_rack", "cell_bank.title", List.of(),
                List.of(stack(Port.LEFT, CELL_RACK_ITEM.get(), 2), stack(Port.TOP, CHARGED_MOON_CELL.get(), 2 * SEATS),
                        stack(Port.FRONT, MOON_CAROUSEL_ITEM.get(), 1), stack(Port.RIGHT, MOON_CELL_GENERATOR_ITEM.get(), 1)),
                List.of(), ProcessStats.unpowered(ticks(false, LOW)), say("assembly"), say("trial"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        retained(builder, recipe.kept().get(0), 62, 28, say("join", CellRackBlock.REACH));
        retained(builder, recipe.kept().get(1), 86, 28, say("cell", EACH));
        retained(builder, recipe.kept().get(2), 119, 69, say("take"));
        retained(builder, recipe.kept().get(3), 164, 69, say("store", EACH));
    }

    CellBankPlate(MachineRecipe recipe) {
        super(recipe, new Modes(power(LOW), power(HIGH)), new Track(10, 111, TRACK), ticks(false, HIGH));
    }

    private boolean held() { return preview().setting(HOLD, 0) != 0; }
    private int watts() { return upgraded() ? HIGH : LOW; }
    private static int count(boolean held) { return held ? SEATS : 2 * SEATS; }
    private static int ticks(boolean held, int watts) {
        return count(held) * CELL * Electrical.TICKS_PER_SECOND / watts;
    }

    private static Component power(int watts) { return Component.literal(EngineeringUnits.power(watts)); }

    @Override int keyAt(double x, double y) {
        return x >= LEFT - 2 && x < LEFT + 46 && y >= 24 && y < 102 ? HOLD : -1;
    }

    @Override void pressKey(int key) {
        var p = preview();
        boolean run = !p.paused();
        long now = now();
        p.settingAt(HOLD, held() ? 0 : 1);
        p.cycleTicks(ticks(held(), watts()), now);
        p.seek(0, now);
        if (run) p.togglePause(now);
    }

    @Override void selectUpgrade(boolean high) {
        super.selectUpgrade(high);
        preview().cycleTicks(ticks(held(), watts()), now());
    }

    private int delivered(double phase) {
        int cycles = (int) (phase * ticks(held(), watts()) / PowerWindow.TICKS);
        return cycles * PowerWindow.TICKS * watts() / Electrical.TICKS_PER_SECOND;
    }

    @Override Component stage(double phase) {
        return Component.literal(EngineeringUnits.energy(delivered(phase)));
    }

    @Override Component inspectionLabel(double phase) {
        return Component.literal(EngineeringUnits.duration((double) delivered(phase) / watts()));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        tip.add(say("paid", stage(phase)));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (keyAt(x, y) == HOLD) {
            tip.add(say(held() ? "release" : "reserve"));
            tip.add(say("lock"));
        } else if (x < 109) {
            tip.add(say("join", CellRackBlock.REACH));
            tip.add(say("cell", EACH));
        } else if (y < 54) {
            tip.add(say("trial"));
        } else {
            tip.add(say("take"));
            tip.add(say("store", EACH));
        }
    }

    @Override void describeMode(ITooltipBuilder tip, boolean high, Ratings readings) {
        int load = high ? HIGH : LOW;
        tip.add(say(high ? "line" : "lens", power(load)));
        tip.add(say("span", Component.literal(EngineeringUnits.duration(Electrical.seconds(ticks(held(), load))))));
    }

    private static void seat(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x-3, y-3, x+19, y+19, RIM);
        g.fill(x-2, y-2, x+18, y+18, INK);
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff12232b);
        g.fill(20, 73, 188, 81, INK);
        g.fill(20, 75, 188, 79, COPPER);
        g.fill(20, 75, 188, 76, GOLD);
        g.fill(108, 24, 199, 53, DARK);
        g.fill(109, 25, 198, 52, INK);
        g.fill(151, 28, 152, 49, DARK);
        seat(g, 62, 28);
        seat(g, 86, 28);
        seat(g, 119, 69);
        seat(g, 164, 69);
        LensPlate.notch(g, 114, 64, 26, 26, GOLD);
        LensPlate.notch(g, 159, 64, 26, 26, COPPER);
        g.fill(186, 63, 194, 91, RIM);
        g.fill(187, 64, 193, 90, INK);
    }

    private void rack(GuiGraphicsExtractor g, int x, int seats, boolean locked) {
        int rim = x == LEFT && overKey(HOLD) ? PAPER : locked ? RED : RIM;
        g.fill(x-1, 54, x+45, 100, INK);
        g.fill(x, 55, x+44, 99, rim);
        g.fill(x+1, 56, x+43, 98, DARK);
        for (int i = 0; i < SEATS; i++) {
            int u = x + ((i == 1 || i == 2) ? 24 : 4), v = i >= 2 ? 79 : 59;
            LensPlate.part(g, u, v, PhaseWheel.full(seats, i) ? 40 : 20, 74, 17, 17);
        }
        int full = PhaseWheel.charged(seats);
        for (int i = 0; i < SEATS; i++) {
            int mark = x+5+i*9;
            g.fill(mark, 98, mark+7, 100, i < full ? locked ? RED : MOON : RIM);
        }
    }

    private int lastJ = -1, lastW;
    private Component energy = Component.empty(), time = Component.empty(), stored = Component.empty();

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        boolean locked = held();
        int spent = delivered(frame.phase()), taken = Math.ceilDiv(spent, CELL);
        int remaining = count(locked) * CELL - spent;
        if (lastJ != remaining || lastW != watts()) {
            energy = Component.literal(EngineeringUnits.energy(remaining));
            time = Component.literal(EngineeringUnits.duration((double) remaining / watts()));
            stored = say("draw", Component.literal(EngineeringUnits.energy(taken * CELL - spent)));
            lastJ = remaining;
            lastW = watts();
        }
        rack(g, RIGHT, RACK[Math.min(taken, SEATS)], false);
        rack(g, LEFT, RACK[Math.max(0, taken - SEATS)], locked);

        int contact = locked ? RED : MINT;
        g.fill(23, 46, 26, 55, locked ? RED : RIM);
        g.fill(9, 28, 51, 46, overKey(HOLD) ? PAPER : RIM);
        g.fill(10, 29, 50, 45, INK);
        g.fill(12, 31, 23, 43, DARK);
        int pin = locked ? 37 : 32;
        g.fill(13, pin, 22, pin+5, contact);
        text(g, locked ? HELD : FREE, 36, 33, 23, contact);

        text(g, ENERGY, 130, 27, 38, SILVER);
        text(g, CLOCK, 175, 27, 40, SILVER);
        text(g, energy, 130, 40, 39, MOON);
        text(g, time, 175, 40, 39, GOLD);
        text(g, stored, 154, 92, 87, SILVER);

        int reserve = taken * CELL - spent;
        int level = 24 * reserve / CELL;
        if (level > 0) g.fill(188, 89-level, 192, 89, MOON);
        int head = 142 + (int)(frame.phase() * count(locked) * 16) % 11;
        for (int i = 0; i < 4; i++) g.fill(head+i, 73+i, head+i+1, 81-i, MINT);

        int at = 10 + Math.round(frame.phase() * TRACK);
        g.fill(9, 108, 195, 114, INK);
        g.fill(10, 109, 194, 113, RIM);
        if (at > 10) g.fill(10, 109, at, 113, GOLD);
        for (int i = 1; i < count(locked); i++) {
            int x = 10 + TRACK * i / count(locked);
            g.fill(x-1, 108, x+1, 114, INK);
        }
        g.fill(at-2, 106, at+2, 116, PAPER);
        g.fill(at, 108, at+1, 114, COPPER);
    }
}
