package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.server.CellDockEntity;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Two physical cells, not an infinite source. The short lane goes straight
/// through; the longer return bends round the two end stations. A reversed
/// receiver leaves the full cell on the last belt until the latch is thrown.
final class CellDockPlate extends ProcessPlate {
    private static final int SWITCH = 0, NORMAL = 0, WRONG = 1, RELEASE = 2;
    private static final int OUT = 4, BACK = OUT + 2, JAWS = CellDockEntity.STROKE;
    private static final int EDGE = 0xff43636a, DECK = 0xff1b3440, COPPER = 0xffac6844;
    private static final int MOON = 0xffc7beff, JAM = 0xffff9861;
    private static final Component POWER = say("power"), LOAD = say("load"), BACKHAUL = say("back"),
            FULL = say("full", Component.literal(EngineeringUnits.energy(Electrical.CELL_BATCH_J))),
            FREE = say("return"), REVERSED = say("out"), QUEUE = say("stuck");
    private static Component say(String key, Object... args) {
        return MachineRecipe.text("cell_run." + key, args);
    }

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.LUNAR, "cell_dock", "cell_run.title", List.of(),
                List.of(stack(Port.LEFT, CELL_RACK_ITEM.get(), 1), stack(Port.FRONT, CELL_DOCK_ITEM.get(), 1),
                        stack(Port.TOP, BELT_ITEM.get(), OUT + BACK), stack(Port.REAR, CELL_DOCK_ITEM.get(), 1),
                        stack(Port.RIGHT, CELL_RACK_ITEM.get(), 1)),
                List.of(), ProcessStats.unpowered(duration(false)), say("assembly"), say("test"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        var kit = recipe.kept();
        retained(builder, kit.get(0), 8, 55, say("charge"));
        retained(builder, kit.get(1), 29, 55, say("supply"));
        retained(builder, kit.get(2), 58, 55, say("pair", OUT, BACK));
        retained(builder, kit.get(3), 159, 55, say("reverse"));
        retained(builder, kit.get(4), 180, 55, say("spend"));
    }

    CellDockPlate(MachineRecipe recipe) {
        super(recipe, new Modes(say("base"), say("fast")), new Track(10, 112, 184), duration(true));
        preview().singlePass();
    }

    private static int duration(boolean fast) { return BACK * BeltTransfer.stepTicks(fast) + 2 * JAWS; }
    private int mode() { return preview().setting(SWITCH, NORMAL); }
    private boolean wrong() { return mode() == WRONG; }
    private int step() { return BeltTransfer.stepTicks(upgraded()); }

    @Override int keyAt(double x, double y) {
        return x >= 85 && x < 150 && y >= 54 && y < 73 ? SWITCH : -1;
    }

    @Override void pressKey(int key) {
        var p = preview();
        long now = now();
        boolean blocked = wrong() && p.frame(now).phase() * duration(upgraded()) >= OUT * step();
        p.settingAt(SWITCH, wrong() ? (blocked ? RELEASE : NORMAL) : WRONG);
        p.seek(0, now);
        p.togglePause(now);
    }

    @Override Component stage(double phase) {
        double age = phase * duration(upgraded());
        if (wrong() && age >= OUT * step()) return QUEUE;
        if (phase >= 1) return say("ready");
        if (age < JAWS) return say("lift");
        return say(age < OUT * step() ? "travel" : "rack");
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        tip.add(stage(phase));
        if (wrong()) tip.add(say("reverse"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (keyAt(x, y) == SWITCH) {
            tip.add(say(wrong() ? "fix" : "break"));
            tip.add(say("reverse"));
        } else if (x < 49) tip.add(say("supply"));
        else if (x > 155) tip.add(say("reverse"));
        else tip.add(say(y < 62 ? "charge" : "spend"));
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings readings) {
        tip.add(say(fast ? "drive" : "pair", OUT, BACK));
        tip.add(say("step", Component.literal(EngineeringUnits.duration(Electrical.seconds(BeltTransfer.stepTicks(fast))))));
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff12232b);
        for (int x : new int[]{5, 156}) {
            g.fill(x, 31, x+43, 95, EDGE);
            g.fill(x+1, 32, x+42, 94, INK);
            g.fill(x+1, 52, x+42, 74, DECK);
            g.fill(x+21, 54, x+22, 72, EDGE);
        }
        for (int y : new int[]{42, 84}) {
            g.fill(19, y-8, 185, y+8, EDGE);
            g.fill(19, y-7, 185, y+7, INK);
            g.fill(19, y-4, 185, y+4, DECK);
            for (int x : new int[]{9, 177}) {
                g.fill(x, y-9, x+18, y+9, EDGE);
                g.fill(x+1, y-8, x+17, y+8, INK);
            }
        }
        LensPlate.notch(g, 26, 52, 22, 22, COPPER);
        LensPlate.notch(g, 156, 52, 22, 22, COPPER);
        g.fill(55, 52, 77, 74, EDGE);
        g.fill(56, 53, 76, 73, INK);
    }

    private static void lane(GuiGraphicsExtractor g, int y, int offset, boolean outbound, int ink) {
        for (int x = 30; x < 174; x += 12) {
            int at = x + (outbound ? offset : 11 - offset);
            g.fill(at, y-6, at+1, y+6, EDGE);
        }
        for (int x = 45; x <= 160; x += 22) {
            for (int d = 0; d < 4; d++) {
                int at = outbound ? x+d : x-d;
                g.fill(at, y-3+d, at+2, y-2+d, ink);
                g.fill(at, y+3-d, at+2, y+4-d, ink);
            }
        }
    }

    /// The first belt immediately owns the outgoing cell. After the last belt,
    /// the receiving dock spends one stroke taking it and one stowing it.
    private int position(float tick, boolean outbound) {
        int trip = (outbound ? OUT : BACK) * step();
        if (wrong() && !outbound) return 186;
        int x;
        if (outbound && mode() == RELEASE) {
            x = 149 + Math.round(37 * Math.min(1, tick / (3 * JAWS)));
        } else if (tick < JAWS) {
            x = 18 + Math.round(23 * tick / JAWS);
        } else if (tick < trip) {
            x = 41 + Math.round(108 * (tick - JAWS) / (trip - JAWS));
        } else {
            x = wrong() ? 149 : 149 + Math.round(37 * Math.min(1, (tick - trip) / (2 * JAWS)));
        }
        return outbound ? x : 204-x;
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float tick = frame.phase() * duration(upgraded());
        boolean jam = wrong() && tick >= OUT * step();
        int offset = (int)(tick * 12 / step()) % 12;
        lane(g, 42, offset, true, jam ? JAM : MINT);
        lane(g, 84, offset, false, wrong() ? EDGE : GOLD);
        text(g, POWER, 26, 21, 45, SILVER);
        text(g, LOAD, 177, 21, 45, SILVER);
        text(g, FULL, 102, 21, 98, MOON);
        text(g, jam ? say("correct") : BACKHAUL, 102, 96, 101, jam ? JAM : GOLD);
        int ink = wrong() ? JAM : MINT;
        g.fill(147, 61, 156, 64, COPPER);
        g.fill(85, 54, 150, 72, overKey(SWITCH) ? PAPER : EDGE);
        g.fill(86, 55, 149, 71, INK);
        g.fill(89, 57, 101, 69, DECK);
        int pin = wrong() ? 57 : 63;
        g.fill(89, pin, 101, pin+6, ink);
        g.fill(90, pin, 100, pin+1, PAPER);
        text(g, wrong() ? REVERSED : FREE, 125, 59, 44, ink);
        if (wrong()) {
            g.fill(159, 33, 162, 53, COPPER);
            g.fill(159, 33, 162, 39, JAM);
            g.fill(159, 46, 162, 52, JAM);
        }
        LensPlate.part(g, position(tick, true)-8, 34, 40, 74, 17, 17);
        LensPlate.part(g, position(tick, false)-8, 76, 20, 74, 17, 17);
        int at = 10 + Math.round(frame.phase() * 184);
        g.fill(9, 109, 195, 115, INK);
        g.fill(10, 110, 194, 114, EDGE);
        if (at > 10) g.fill(10, 110, at, 114, jam ? JAM : MINT);
        g.fill(at-2, 107, at+2, 117, PAPER);
        g.fill(at, 109, at+1, 115, COPPER);
    }
}
