package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.RESERVE_MB;

import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.ReserveGlass;
import io.github.tki_sor.veilmatics.simulation.SaddleTrial;
import io.github.tki_sor.veilmatics.simulation.SaddleTrial.View;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// The high lane is viewed broadside. The second liquid comes out of the
/// plane, seen end-on through the round copper window. Only the independent
/// pressure test can light that window, never a standing water column.
final class SaddlePlate extends ProcessPlate {
    private static final Identifier PARTS = texture("saddle_parts");
    private static final int BELOW = 0, LIP = 1, DRIVE = 2, JOINT = 3, TURN = 4;
    private static final int LEFT = 33, TOP = 26, WIDTH = 110, HEIGHT = 54;
    private static final List<ServiceTag> LINKS = List.of(Route.BUFFER.at(156,78), Route.PRIMER.at(181,78));
    private static final String[] TOOLS = {"arch.tank", "arch.tube", "arch.sleeve"};
    private static final Component BELOW_NAME = text("arch.less"), LIP_NAME = text("arch.edge");
    private static final Component TEST = text("arch.try"), STOP = text("arch.stop"),
            JOIN = text("arch.join"), SPLIT = text("arch.split");
    private View lastView;
    private SaddleTrial.Column level;
    private Component reading, status;

    SaddlePlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("arch.high"), text("arch.low")), new Track(112,110,84), SaddleTrial.TICKS);
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < TOOLS.length; i++)
            retained(builder, recipe.kept().get(i), 149 + 17*i, 24, text(TOOLS[i]));
    }

    @Override List<ServiceTag> tags() { return LINKS; }

    View view() {
        if (preview().setting(2, 0) != 0) return View.SHARED;
        return upgraded() ? View.WATER_UNDER : View.WATER_OVER;
    }

    int water() { return preview().setting(0, SaddleTrial.START_MB); }
    boolean pumping() { return preview().setting(1, 1) != 0; }
    private void settle(int water) {
        preview().settingAt(0, water);
        preview().settingAt(1, 0);
    }

    @Override void selectUpgrade(boolean advanced) {
        preview().settingAt(2, 0);
        super.selectUpgrade(advanced);
    }

    @Override boolean regulator(double x, double y) {
        return x >= 4 && x < 33 && y >= 24 && y < 92;
    }

    @Override void adjust(double x, double y) {
        int quarter = Math.clamp((int) Math.round((81-y)*64/48), 0, 64);
        settle(quarter * (RESERVE_MB / 64));
    }

    @Override int keyAt(double x, double y) {
        if (x >= 149 && x < 199 && y >= 60 && y < 74) return x < 174 ? BELOW : LIP;
        if (x >= 5 && x < 105 && y >= 99 && y < 117) return x < 55 ? DRIVE : JOINT;
        if (x >= 56 && x < 121 && y >= 26 && y < 67) return TURN;
        return -1;
    }

    @Override void pressKey(int key) {
        switch (key) {
            case BELOW, LIP -> settle(view().firstWet() - (key == BELOW ? 1 : 0));
            case DRIVE -> {
                boolean start = !pumping();
                preview().settingAt(1, start ? 1 : 0);
                if (start) {
                    preview().seek(.10, now());
                    preview().togglePause(now());
                }
            }
            case JOINT -> preview().settingAt(2, view() == View.SHARED ? 0 : 1);
            case TURN -> selectUpgrade(!upgraded());
        }
    }

    @Override Component stage(double phase) {
        var stroke = view().pulse(phase, pumping());
        return text(stroke.refused() ? "arch.refused" : stroke.hot() ? "arch.two"
                : stroke.flowing() ? "arch.water" : "arch.head");
    }

    @Override Component inspectionLabel(double phase) {
        return Component.literal(Math.round(phase * 100) + "%");
    }

    private void updateColumn() {
        if (lastView == view() && level.volume() == water()) return;
        lastView = view();
        level = lastView.settle(water());
        reading = Component.literal(volume(level.volume()));
        status = text(!level.inlet() ? "arch.no_head" : !level.through() ? "arch.ramp"
                : lastView.arch() ? "arch.above" : "arch.bottom");
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        updateColumn();
        var stroke = lastView.pulse(frame.phase(), pumping());
        int row = lastView.ordinal() * HEIGHT;
        part(g, LEFT, TOP, 0, row, WIDTH, HEIGHT);
        int line = 57 - Math.round(64 * level.height());
        int gauge = 81 - Math.round(level.volume() * 48f / RESERVE_MB);
        if (gauge < 81) {
            g.fill(13, gauge, 29, 81, 0xFF245875);
            g.fill(15, gauge, 25, 81, 0xFF3789A9);
            g.fill(13, gauge, 29, gauge+1, WATER);
            g.fill(14, gauge, 15, Math.min(81,gauge+8), 0xFF76BCCB);
        }
        part(g, 3, gauge - 2, 225, adjusting() ? 108 : 92, 8, 5);
        if (level.inlet()) {
            // Round inward, never paint a dry lip or hide its first wet pixel.
            int cap = level.through() && lastView.arch() ? 42 : 62;
            int top = Math.clamp(line, TOP, cap);
            int length = level.through() ? WIDTH : 45;
            part(g, LEFT, top, WIDTH, row+top-TOP, length, HEIGHT-(top-TOP));
        }
        if (stroke.flowing()) {
            int begin = (int)(stroke.tail() * WIDTH);
            int end = (int)Math.ceil(stroke.front() * WIDTH);
            part(g, LEFT + begin, TOP, WIDTH + begin, row, end - begin, HEIGHT);
            int lane = Math.min(end - 1, begin + (end - begin) * 4 / 5);
            int up = lastView.arch() ? Math.round(Math.clamp((28 - Math.abs(lane-55))*20f/18, 0, 20)) : 0;
            if (lane > 6 && lane < WIDTH-6) {
                g.fill(LEFT+lane-2,52-up,LEFT+lane+1,54-up,0xFFAFEDFA);
                g.fill(LEFT+lane-3,55-up,LEFT+lane-1,56-up,0xFF76CADD);
            }
        }
        if (lastView == View.SHARED || stroke.hot()) {
            int kind = lastView == View.SHARED ? (stroke.refused() ? 2 : 3) : frame.pulse(5) > .5F ? 1 : 0;
            part(g, 78, lastView == View.WATER_UNDER ? 27 : 47, 222, kind*22, 21, 21);
        }
        if (overKey(TURN)) g.fill(61, 70, 115, 71, MINT);
        ProcessArt.text(g, stroke.flowing() ? stage(frame.phase()) : status, 88, 80, 104,
                stroke.refused() ? RED : stroke.hot() ? GOLD : stroke.flowing() || level.through() ? MINT : SILVER);
        ProcessArt.text(g, reading, 174, 47, 47, WATER);
        ProcessArt.text(g, BELOW_NAME, 161, 63, 21, overKey(BELOW) ? PAPER : GOLD);
        ProcessArt.text(g, LIP_NAME, 186, 63, 21, overKey(LIP) ? PAPER : MINT);
        ProcessArt.text(g, pumping() ? STOP : TEST, 29, 104, 45, overKey(DRIVE) ? GOLD : PAPER);
        ProcessArt.text(g, lastView == View.SHARED ? SPLIT : JOIN, 80, 104, 45, overKey(JOINT) ? GOLD : PAPER);
        int head = 112 + Math.round(frame.phase() * 84);
        if (head > 112) g.fill(112, 110, head, 112, stroke.hot() ? GOLD : WATER);
        g.fill(head-1, 108, head+2, 114, GOLD);
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int width, int height) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, width, height, 256, 192);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean low, Ratings ignored) {
        tip.add(text("arch.threshold", volume(low ? SaddleTrial.PLAIN_MB : SaddleTrial.ARCH_MB)));
        tip.add(text("arch.swap"));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        tip.add(text("arch.cycle"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (key == BELOW || key == LIP) {
            tip.add(text(key == BELOW ? "arch.before" : "arch.after",
                    volume(view().firstWet() - (key == BELOW ? 1 : 0))));
        } else if (key == DRIVE) {
            tip.add(text("arch.cycle"));
            tip.add(text("arch.relative"));
        } else if (key == JOINT) {
            tip.add(text("arch.isolate"));
            tip.add(text("arch.pin"));
        } else if (key == TURN) {
            tip.add(text("arch.swap"));
            tip.add(text("arch.window"));
        } else if (regulator(x,y) || x >= 149 && y >= 44 && y < 59) {
            tip.add(text("arch.drag", volume(water())));
            tip.add(text("arch.threshold", volume(view().firstWet())));
        } else if (x > 32 && x < 145 && y < 95) tip.add(text("arch.relative"));
    }
}
