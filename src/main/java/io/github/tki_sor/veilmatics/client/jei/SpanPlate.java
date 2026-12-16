package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.FeederTrial.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import io.github.tki_sor.veilmatics.simulation.SpanLoss;

/// Stretch one valley crossing, switch in a second winding and cut a lane.
/// None of this issues a power request to the world.
final class SpanPlate extends ProcessPlate {
    private static final Identifier PARTS = texture("span_parts");
    private static final String[] DEVICES = {"mast", "coil", "feed"};
    private static final int BASE = 0, TOP = 1, MILL = 2, PUMP = 3, CRANE = 4, TIE = 5;
    private static final Component VOLTS = Component.literal(Electrical.VOLTAGE + " V");
    private static final Component STEP_UP = Component.literal(2 * Electrical.VOLTAGE + " V");
    private static final Scrubber FLOW = new Scrubber() {
        @Override public boolean contains(double x, double y) {
            return x >= 57 && x < 147 && y >= 66 && y < 75;
        }
        @Override public double fraction(double x, double y) { return (x - 57) / 90; }
    };
    private int signature = -1;
    private Results last;
    private Component sent, received, gap, distance;

    SpanPlate(MachineRecipe recipe) {
        super(recipe, new Modes(VOLTS, STEP_UP), FLOW, TICKS);
    }

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.POWER_GRID, "span", "grid.span", List.of(),
                List.of(stack(Port.BOTTOM, ContentRegistry.SPAN_MAST.get(), 2),
                        stack(Port.TOP, ContentRegistry.LINE_WINDING.get(), 2),
                        stack(Port.LEFT, ContentRegistry.POWER_CABLE.get(), 2)),
                List.of(), ProcessStats.unpowered(TICKS),
                text("grid.survey"), text("grid.tally", EngineeringUnits.power(UNIT_W)));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < DEVICES.length; ++i)
            retained(builder, recipe.kept().get(i), 5 + i * 23, 101, text("grid." + DEVICES[i]));
    }

    private int length() { return preview().setting(0, 20); }
    private int flags() { return preview().setting(1, 0); }
    private int tap(int k) { return preview().setting(2 + (k >> 1), 0x44) >> (4 * (k & 1)) & 15; }

    private static String rate(int joules) {
        return EngineeringUnits.power((double) joules / SECONDS);
    }

    private Results sample() {
        int width = length(), bits = flags();
        int key = width | bits << 7 | tap(BASE) << 9 | tap(TOP) << 12 | tap(MILL) << 15
                | tap(PUMP) << 18 | (upgraded() ? 1 << 21 : 0);
        if (signature == key) return last;
        signature = key;
        var plan = new Plan(width, upgraded(), (bits & 1) != 0, (bits & 2) != 0,
                tap(BASE), tap(TOP), tap(MILL), tap(PUMP));
        last = run(plan);
        sent = Component.literal(rate(last.paid()));
        received = Component.literal(rate(last.received()));
        distance = Component.literal(width + " m");
        gap = !plan.connected() ? text("grid.stranded")
                : text("grid.drop", rate(last.loss()));
        return last;
    }

    private static int point(int length) { return 44 + length * 2; }

    @Override int keyAt(double x, double y) {
        if (y >= 99 && y < 119) {
            if (x >= 75 && x < 136) return CRANE;
            if (x >= 139 && x < 200) return TIE;
        }
        int side = x >= 2 && x < 23 ? BASE : x >= 181 && x < 202 ? MILL : -1;
        if (side < 0) return -1;
        if (y >= 22 && y < 43) return side + 1;
        if (y >= 45 && y < 66) return side;
        return -1;
    }

    @Override void pressKey(int k) {
        if (k == CRANE || k == TIE) {
            if (!upgraded()) selectUpgrade(true);
            preview().settingAt(1, flags() ^ (k == CRANE ? 1 : 2));
        } else if (k >= BASE && k <= PUMP) {
            if ((k & 1) != 0 && !upgraded()) {
                selectUpgrade(true);
                return;
            }
            int pair = k & ~1;
            int value = (tap(k) + 1) % (UNITS + 1);
            int lo = k == pair ? value : tap(pair);
            int hi = k == pair ? tap(pair + 1) : value;
            preview().settingAt(2 + (k >> 1), lo | hi << 4);
        }
    }

    @Override boolean regulator(double x, double y) {
        return x >= 43 && x <= 178 && y >= 85 && y < 98
                || Math.abs(x - point(length())) <= 8 && y >= (upgraded() ? 21 : 41) && y <= 66;
    }

    @Override void adjust(double x, double y) {
        preview().settingAt(0, Math.clamp(Math.round((x - 44) / 2), SpanLoss.MIN, SpanLoss.BOOST_MAX));
    }

    @Override Component stage(double phase) {
        return sample().plan().boosted() ? STEP_UP : sample().plan().connected() ? VOLTS : text("grid.stranded");
    }

    @Override Component inspectionLabel(double phase) {
        sample();
        return distance;
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 112, 64);
    }

    private static int sag(int x, int size, int length) {
        return Math.round(2.4f * (SpanLoss.height(true, length, 0)
                - SpanLoss.height(true, length, (float) x / size)));
    }

    private static void line(GuiGraphicsExtractor g, int y, int length, int paid, float phase, int ink) {
        int from = 36, size = point(length) - 4 - from;
        int color = paid > 0 ? ink : SILVER;
        int start = 0, last = 0;
        for (int i = 1; i <= size + 1; ++i) {
            int d = i > size ? -1 : sag(i, size, length);
            if (d == last) continue;
            g.fill(from + start, y + last, from + i, y + last + 3, 0xff0c1721);
            g.fill(from + start, y + last + 1, from + i, y + last + 2, color);
            last = d;
            start = i;
        }
        if (paid <= 0) return;
        int count = 1 + (size - 1) / 32;
        for (int i = 0; i < count; ++i) {
            int offset = (int) (size * ((phase * 3 + (double) i / count) % 1));
            int px = from + offset, py = y + sag(offset, size, length);
            g.fill(px - 1, py, px + 2, py + 3, 0x88fff3a7);
            g.fill(px, py, px + 1, py + 3, 0xfffffad5);
        }
    }

    private void tapLights(GuiGraphicsExtractor g, int key, int delivered) {
        int x = key <= TOP ? 2 : 181;
        int y = (key & 1) == 0 ? 45 : 22;
        if (!upgraded() && (key & 1) != 0) {
            g.fill(x, y, x + 21, y + 21, 0xb310212b);
        } else {
            int ink = key <= TOP ? GOLD : MINT;
            for (int i = 0; i < tap(key); ++i) {
                int u = x + 3 + 4 * i;
                int pixels = Math.clamp((7 * delivered + UNIT_J * STEPS / 2) / (UNIT_J * STEPS) - i * 7, 0, 7);
                g.fill(u, y + 10, u + 3, y + 17, key <= TOP ? 0xff72472b : 0xff22555c);
                if (pixels > 0) g.fill(u, y + 17 - pixels, u + 3, y + 17, ink);
                g.fill(u, y + 9, u + 3, y + 10, PAPER);
            }
        }
        if (overKey(key)) g.fill(x + 2, y + 19, x + 19, y + 20, PAPER);
    }

    private void lever(GuiGraphicsExtractor g, int x, int key, boolean on, String whenOn, String whenOff) {
        part(g, x + (on ? 12 : 4), 102, on ? 85 : 65, 1, 9, 13);
        ProcessArt.text(g, text(on ? whenOn : whenOff), x + 42, 105, 34, overKey(key) ? PAPER : on ? MINT : SILVER);
        if (!upgraded()) g.fill(x + 2, 101, x + 59, 117, 0x4d0a1821);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var r = sample();
        Plan p = r.plan();
        float phase = frame.phase();
        int right = point(p.length()), cut = p.pair() ? 0 : 20;
        part(g, 24, 21 + cut, 0, cut, 16, 46 - cut);
        part(g, right - 8, 21 + cut, 32, cut, 16, 46 - cut);
        if (p.connected()) line(g, 42, p.length(), r.baseJ(), phase, 0xffeca756);
        if (p.boosted()) line(g, 22, p.length(), r.topJ(), phase, 0xff68cec2);
        if (p.pair() && p.blocked()) part(g, (32 + right) / 2 - 5, 19, 65, 20, 10, 13);
        if (p.tied()) {
            for (int x : new int[]{32, right}) {
                g.fill(x - 1, 39, x + 1, 47, r.sharedJ() > 0 ? MINT : SILVER);
                if (r.sharedJ() > 0) {
                    int dy = (int) (phase * 4 % 1 * 7);
                    g.fill(x - 2, 39 + dy, x + 2, 40 + dy, PAPER);
                }
            }
        }
        tapLights(g, BASE, r.baseJ());
        tapLights(g, TOP, r.topJ());
        tapLights(g, MILL, r.firstJ());
        tapLights(g, PUMP, r.secondJ());
        ProcessArt.text(g, sent, 29, 73, 49, GOLD);
        ProcessArt.text(g, received, 174, 73, 49, MINT);
        ProcessArt.text(g, gap, 102, 76, 86, p.connected() ? SILVER : 0xffff8154);
        ProcessArt.text(g, distance, 20, 87, 36, PAPER);
        int mark = 57 + (int) (phase * 88);
        g.fill(mark, 67, mark + 1, 69, r.paid() > 0 ? MINT : SILVER);
        g.fill(right - 2, 86, right + 3, 96, adjusting() ? PAPER : GOLD);
        g.fill(right, 88, right + 1, 94, 0xff0c1e29);
        int need = r.received() + r.shortfall();
        for (int i = 0; i < 4 && need > 0; ++i) {
            int x = 184 + 4 * i;
            g.fill(x, 89, x + 2, 93, need * (i + 1) <= 4 * r.received() ? MINT : 0xffc76336);
        }
        lever(g, 75, CRANE, p.pair() && p.blocked(), "grid.beam", "grid.open");
        lever(g, 139, TIE, p.pair() && p.assist(), "grid.lend", "grid.splitBus");
    }

    @Override void describeMode(ITooltipBuilder tip, boolean stepUp, Ratings ignored) {
        tip.add(text(stepUp ? "grid.highV" : "grid.lowV"));
        tip.add(text("grid.tally", EngineeringUnits.power(UNIT_W)));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var r = sample();
        Plan p = r.plan();
        int key = keyAt(x, y);
        switch (key) {
            case BASE, TOP, MILL, PUMP -> {
                if ((key & 1) != 0 && !p.pair()) {
                    tip.add(text("grid.addCoil"));
                    return;
                }
                int paid = switch (key) {
                    case BASE -> r.baseJ();
                    case TOP -> r.topJ();
                    case MILL -> r.firstJ();
                    default -> r.secondJ();
                };
                tip.add(text(key <= TOP ? "grid.offer" : "grid.ask", EngineeringUnits.power(tap(key) * UNIT_W), rate(paid)));
                tip.add(text("grid.notch", EngineeringUnits.power(UNIT_W)));
            }
            case CRANE -> tip.add(text(p.pair() && p.blocked() ? "grid.raiseBeam" : "grid.lowerBeam"));
            case TIE -> {
                tip.add(text(p.pair() && p.assist() ? "grid.untie" : "grid.tie"));
                tip.add(text("grid.shared", rate(r.sharedJ())));
            }
            default -> {
                if (y >= 98) return;
                tip.add(text("grid.survey"));
                tip.add(text("grid.arrival", rate(r.paid()), rate(r.received())));
                tip.add(text("grid.deficit", rate(r.loss()), rate(r.shortfall())));
                if (p.pair() && p.blocked()) tip.add(text(p.connected() ? "grid.reduced" : "grid.raiseBeam"));
                else if (!p.connected()) tip.add(text("grid.highV"));
            }
        }
    }
}
