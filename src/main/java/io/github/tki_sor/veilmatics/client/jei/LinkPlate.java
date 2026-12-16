package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.ImpulsePlate.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;
import static io.github.tki_sor.veilmatics.simulation.TankLinkTrial.*;

import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.TankLink;
import io.github.tki_sor.veilmatics.simulation.TankLinkTrial;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// The cyan level and brass reserve are independent controls. The middle
/// shoe changes only this experiment and never writes a real valve.
final class LinkPlate extends ProcessPlate {
    private static final int SWAP = 0, RESET = 1, TAP = 2;
    private static final int FOOT = 98, LEFT = 24, RIGHT = 180;
    private static final int ML_PER_PIXEL = SIZE / 48;
    private static final List<ServiceTag> LINKS = List.of(Route.CANOPY.at(166, 24), Route.BUFFER.at(185, 24));
    private static final List<Component> KEYS = List.of(text("equalize.swap"), text("equalize.reset"));
    private static final String[] DETAILS = {"tanks", "glass", "tube", "switch"};
    private int slot;
    private int last = -1;
    private TankLinkTrial test;
    private Component a, b, floorA, floorB, balance, transferred;

    LinkPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("equalize.base"), text("equalize.side")), new Track(11, 114, 182), LENGTH);
        preview().singlePass();
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < DETAILS.length; i++)
            retained(builder, recipe.kept().get(i), 7 + 23 * i, 24, text("equalize." + DETAILS[i]));
    }

    static void sheet(GuiGraphicsExtractor g, MachineRecipe recipe) {
        body(g);
        for (int i = 0; i < DETAILS.length; i++) well(g, 7 + 23 * i, 24);
        vessel(g, LEFT);
        vessel(g, RIGHT);
        g.fill(9, 112, 195, 117, VOID);
        g.fill(11, 114, 193, 115, STEEL);
    }

    private static void vessel(GuiGraphicsExtractor g, int x) {
        g.fill(x - 16, 49, x + 16, FOOT, STEEL);
        g.fill(x - 14, 50, x + 14, FOOT, VOID);
        g.fill(x - 17, 46, x + 17, 50, COPPER);
        g.fill(x - 16, 46, x + 16, 47, GOLD);
        g.fill(x - 12, 44, x + 12, 46, EDGE);
        g.fill(x - 18, FOOT, x + 18, FOOT + 4, SHADE);
        g.fill(x - 17, FOOT, x + 17, FOOT + 2, COPPER);
        g.fill(x - 14, FOOT + 4, x + 14, FOOT + 6, STEEL);
        g.fill(x - 13, FOOT + 6, x - 6, FOOT + 8, SHADE);
        g.fill(x + 6, FOOT + 6, x + 13, FOOT + 8, SHADE);
    }

    @Override List<ServiceTag> tags() { return LINKS; }

    TankLinkTrial rig() {
        var memory = preview();
        var seed = new Setup(memory.setting(0, HIGH), memory.setting(1, LOW),
                memory.setting(2, 0), memory.setting(3, 0), upgraded(), memory.setting(4, 0) != 0);
        if (test == null || !seed.equals(test.initial())) {
            test = new TankLinkTrial(seed);
            floorA = label(seed.reserveLeft());
            floorB = label(seed.reserveRight());
            last = -1;
        }
        return test;
    }

    private static Component label(int amount) { return Component.literal(volume(amount)); }

    private static int handle(double x, double y) {
        if (y < 45 || y >= 106) return -1;
        if (x >= 5 && x < 43) return 0;
        if (x >= 161 && x < 199) return 1;
        if (x >= 43 && x < 72) return 2;
        if (x >= 132 && x < 161) return 3;
        return -1;
    }

    @Override boolean regulator(double x, double y) { return handle(x, y) >= 0; }

    @Override void beginAdjust(double x, double y) {
        slot = handle(x, y);
        adjust(x, y);
    }

    @Override void adjust(double x, double y) {
        if (slot < 0) return;
        int value = slot < 2 ? ML_PER_PIXEL * Math.clamp(Math.round(FOOT - y), 0, 48)
                : 1000 * Math.clamp(Math.round((FOOT - y) / 2), 0, 16);
        preview().settingAt(slot, value);
        restart();
    }

    private void restart() {
        long at = now();
        preview().seek(0, at);
        if (preview().paused()) preview().togglePause(at);
    }

    @Override int keyAt(double x, double y) {
        if (inside(x, y, 97, 23, 31, 18)) return SWAP;
        if (inside(x, y, 129, 23, 31, 18)) return RESET;
        if (inside(x, y, 84, 64, 36, 38)) return TAP;
        return -1;
    }

    @Override void pressKey(int key) {
        var was = rig().initial();
        if (key == SWAP) {
            preview().settingAt(0, was.right());
            preview().settingAt(1, was.left());
        } else if (key == RESET) {
            for (int i = 0; i < 5; i++) preview().settingAt(i, -1);
            selectUpgrade(false);
        } else if (key == TAP) {
            // Closing a valve arrests the water where the player saw it:
            // it must not restore the starting fill or lose a partial dose.
            var held = rig().at(Math.max(0, last));
            preview().settingAt(0, held.left());
            preview().settingAt(1, held.right());
            preview().settingAt(4, was.shut() ? 0 : 1);
        } else return;
        restart();
    }

    private static Component status(Setup s, Frame f, int step) {
        String key;
        if (s.shut()) key = "closed";
        else if (f.change() != 0) key = f.change() > 0 ? "right" : "left";
        else if (f.even()) key = "done";
        else if (step == 0) key = "wait";
        else key = s.side() && Math.max(f.left(), f.right()) <= TankLink.SILL ? "sill" : "limit";
        return text("equalize." + key);
    }

    @Override Component stage(double phase) {
        return text("equalize.title");
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var sim = rig();
        var s = sim.initial();
        int step = position(frame.phase());
        var f = sim.at(step);
        if (step != last) {
            last = step;
            a = label(f.left());
            b = label(f.right());
            balance = status(s, f, step);
            transferred = label(Math.abs(s.left() - f.left()));
        }
        for (int key = 0; key < 2; key++) {
            int x = 97 + key * 32;
            g.fill(x, 24, x + 31, 40, overKey(key) ? STEEL : FACE);
            g.fill(x + 3, 39, x + 28, 40, overKey(key) ? GOLD : EDGE);
            ProcessArt.text(g, KEYS.get(key), x + 15, 28, 28, overKey(key) ? PAPER : SILVER);
        }

        int y = s.side() ? FOOT - TankLink.SILL / ML_PER_PIXEL : FOOT + 7;
        int move = Integer.signum(f.change());
        int light = move > 0 ? MINT : move < 0 ? WATER : STEEL;
        int phase = (int) Math.floor(frame.phase() * LENGTH * 2) % 20;
        line(g, y, move, phase, light);
        gauge(g, LEFT, 0, f.left(), s.reserveLeft(), a, floorA);
        gauge(g, RIGHT, 1, f.right(), s.reserveRight(), b, floorB);
        valve(g, y, move, s.shut(), light);
        ProcessArt.text(g, balance, 102, 45, 58, s.shut() ? RED : move == 0 ? PAPER : light);
        ProcessArt.text(g, transferred, 102, 56, 44, SILVER);

        // Each notch is exactly one 500 ms slot. After the last stroke
        // leave the rest dark; there is no liquid in motion past it.
        for (int i = 1; i <= STEPS; i++) {
            int n = sim.at(i).change();
            if (n == 0) break;
            int x = 11 + 7 * (i - 1);
            g.fill(x, 113, x + 6, 116, i > step ? STEEL : n > 0 ? MINT : WATER);
        }
        int cursor = 11 + Math.round(182 * frame.phase());
        g.fill(cursor - 1, 111, cursor + 1, 118, PAPER);
    }

    @Override void selectUpgrade(boolean advanced) {
        boolean changed = upgraded() != advanced;
        super.selectUpgrade(advanced);
        if (changed) restart();
    }

    private static void line(GuiGraphicsExtractor g, int y, int move, int phase, int light) {
        if (y > FOOT) {
            for (int x : new int[]{LEFT, RIGHT}) {
                g.fill(x - 3, FOOT, x + 3, y + 3, COPPER);
                g.fill(x - 1, FOOT, x + 1, y + 1, move == 0 ? INK : WATER);
            }
        }
        g.fill(LEFT, y - 3, RIGHT, y + 3, EDGE);
        g.fill(LEFT, y - 2, RIGHT, y + 2, INK);
        if (move == 0) return;
        g.fill(LEFT, y - 1, RIGHT, y + 1, 0xff267299);
        for (int j = 0; j < 7; j++) {
            int x = LEFT + 3 + j * 20 + (move > 0 ? phase : 19 - phase);
            g.fill(x, y - 1, x + 8, y + 1, light);
            g.fill(move > 0 ? x + 6 : x, y - 1, move > 0 ? x + 8 : x + 2, y + 1, PAPER);
        }
    }

    private void gauge(GuiGraphicsExtractor g, int x, int index, int water, int floor, Component total,
                       Component reserve) {
        int side = index == 0 ? 1 : -1;
        int y = FOOT - Math.ceilDiv(water, ML_PER_PIXEL);
        if (water > 0) {
            g.fill(x - 14, y, x + 14, FOOT, 0xff145579);
            g.fill(x - 13, y, x + 12, Math.min(y + 7, FOOT), 0xff1e80a3);
            g.fill(x - 14, y, x + 14, y + 1, adjusting() && slot == index ? PAPER : WATER);
            if (y < FOOT - 1) g.fill(x - 12, y + 1, x - 10, FOOT, 0xff398ba3);
        }
        for (int h = 4; h < 48; h += 4) {
            int mark = x - 14 * side;
            int stop = mark + side * (h % 16 == 0 ? 6 : 3);
            g.fill(Math.min(mark, stop), FOOT - h, Math.max(mark, stop), FOOT - h + 1, SILVER);
        }
        g.fill(x - 16, FOOT - 33, x - 10, FOOT - 31, COPPER);
        g.fill(x + 10, FOOT - 33, x + 16, FOOT - 31, COPPER);
        int label = y < 74 ? 81 : 54;
        g.fill(x - 15, label - 1, x + 15, label + 10, 0xcd0d1920);
        ProcessArt.text(g, total, x, label, 29, PAPER);

        int slider = x + 27 * side;
        int mark = FOOT - floor / ML_PER_PIXEL;
        int ink = adjusting() && slot == index + 2 ? PAPER : GOLD;
        g.fill(slider - 2, FOOT - 33, slider + 2, FOOT + 1, SHADE);
        g.fill(slider - 1, FOOT - 32, slider, FOOT + 1, COPPER);
        g.fill(slider - 5, mark - 2, slider + 5, mark + 3, COPPER);
        g.fill(slider - 5, mark - 1, slider + 5, mark, ink);
        g.fill(Math.min(slider, x + side * 6), mark, Math.max(slider, x + side * 6), mark + 1, ink);
        ProcessArt.text(g, reserve, slider + side * 5, 53, 26, ink);
    }

    private void valve(GuiGraphicsExtractor g, int y, int move, boolean shut, int light) {
        g.fill(98, 79, 106, y + 4, SHADE);
        g.fill(100, 79, 103, y + 3, COPPER);
        g.fill(94, y - 5, 110, y + 4, COPPER);
        g.fill(94, y - 4, 110, y - 3, GOLD);
        g.fill(96, y - 2, 108, y + 2, shut ? RED : light);
        g.fill(90, 72, 114, 90, SHADE);
        g.fill(93, 69, 111, 93, COPPER);
        g.fill(91, 73, 113, 89, COPPER);
        g.fill(94, 70, 110, 72, overKey(TAP) ? PAPER : GOLD);
        g.fill(94, 73, 110, 89, VOID);
        g.fill(93, 75, 111, 87, VOID);
        if (shut) {
            g.fill(100, 74, 104, 88, RED);
        } else if (move == 0) {
            g.fill(96, 78, 108, 80, MINT);
            g.fill(96, 82, 108, 84, MINT);
        } else {
            g.fill(95, 80, 109, 82, light);
            for (int h = 0; h < 5; h++) {
                int x = 101 + (4 + h) * move - 2 * move;
                g.fill(x, 76 + h, x + 2, 86 - h, light);
            }
        }
        if (overKey(TAP)) g.fill(99, 93, 105, 94, PAPER);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean side, Ratings ignored) {
        tip.add(text(side ? "equalize.along" : "equalize.under"));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var model = rig();
        var f = model.at(position(phase));
        tip.add(text("equalize.moved", volume(Math.abs(model.initial().left() - f.left())), volume(f.left() + f.right())));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int button = keyAt(x, y);
        if (button >= 0) {
            tip.add(text(button == TAP ? "equalize.switch" : button == SWAP ? "equalize.flip" : "equalize.restore"));
            return;
        }
        int hand = handle(x, y);
        if (hand >= 0) {
            var s = rig().initial();
            tip.add(text("equalize.start", volume((hand & 1) == 0 ? s.left() : s.right())));
            tip.add(text("equalize.floor", volume((hand & 1) == 0 ? s.reserveLeft() : s.reserveRight())));
            tip.add(text(hand < 2 ? "equalize.tanks" : "equalize.mark"));
        } else if (inside(x, y, 73, 41, 58, 23)) {
            var sample = rig();
            var f = sample.at(Math.max(last, 0));
            tip.add(text("equalize.moved", volume(Math.abs(sample.initial().left() - f.left())),
                    volume(f.left() + f.right())));
        }
    }
}
