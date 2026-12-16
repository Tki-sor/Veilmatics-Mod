package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.MINT;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.TraceInk;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.TraceRollItem;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Playback;
import io.github.tki_sor.veilmatics.simulation.TraceExamples;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// The paper is also the timeline. Ratchet keys visit every contact,
/// including transitions closer than one pixel on a long roll.
final class TracePlate extends ProcessPlate {
    private static final int SOURCE = 1, GEAR = 2, BACK = 3, AHEAD = 4, LANE = 5, PIN = 9;
    private static final int LEFT = 43, LENGTH = 118, TOP = 45, PITCH = 14;
    private static final int WATER = 0, JAM = 1, TAKEN = 2;
    private static final Component[] LABELS = {text("trace.water"), text("trace.belt"), text("trace.measured")};
    private static final Component[] DIGITS = IntStream.rangeClosed(0, 15)
            .mapToObj(i -> Component.literal(Integer.toString(i))).toArray(Component[]::new);
    private static final Component[] POLES = IntStream.range(0, 4)
            .mapToObj(i -> Component.translatable("chart.veilmatics.pin." + i)).toArray(Component[]::new);
    private static final Component[] GEARS = {
            Component.literal("1×"), Component.literal("1/2×"), Component.literal("1/4×")};
    private static final Component ZERO = Component.literal("0 s");
    private static final Component[] SIGNALS = {text("trace.dose"), text("trace.track_jade"),
            text("trace.track_brass"), text("trace.cam"), text("trace.tally"),
            text("trace.backlog"), text("trace.fault"), text("trace.call")};
    private static final Scrubber GRAPH = new Scrubber() {
        @Override public boolean contains(double x, double y) {
            return x >= 37 && x < 167 && y >= 43 && y < 118;
        }
        @Override public double fraction(double x, double y) {
            return Math.clamp((x - LEFT) / (LENGTH - 1), 0, 1);
        }
    };
    private Playback run;
    private TraceInk chart;
    private Component half, span;

    static MachineRecipe lesson() {
        return card(Machine.INTERLOCK, "trace", "trace.title", List.of(),
                List.of(stack(Port.REAR, ContentRegistry.CHART_RECORDER_ITEM.get(), 1),
                        stack(Port.LEFT, ContentRegistry.TRACE_ROLL.get(), 1),
                        stack(Port.FRONT, ContentRegistry.TAPE_DECK_ITEM.get(), 1)),
                List.of(), ProcessStats.unpowered(TraceExamples.WATER.ticks()),
                text("trace.instructions"), text("trace.once"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        var hints = new String[] {"record", "paper", "play"};
        for (int i = 0; i < 3; i++) {
            builder.addSlot(CRAFTING_STATION, 8 + 86 * i, 24).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("trace.slot." + hints[i])));
        }
    }

    TracePlate(MachineRecipe recipe) { super(recipe, null, GRAPH); }

    void focus(IFocusGroup focuses) {
        for (var f : focuses.getAllFocuses()) {
            var stack = f.getTypedValue().getItemStack().orElse(null);
            if (stack == null || !stack.is(ContentRegistry.TRACE_ROLL.get())) continue;
            var roll = TraceRollItem.read(stack);
            if (roll.blank()) continue;
            preview().chart = roll;
            preview().settingAt(0, TAKEN);
            drive();
            return;
        }
    }

    void cue(TraceLookup.Cue cut) {
        var trace = cut.sheet();
        if (trace.blank()) return;
        var playback = preview();
        playback.chart = trace;
        playback.settingAt(0, TAKEN);
        var deck = drive();
        int i = Math.clamp(cut.point(), 0, trace.changes());
        int hold = Math.clamp((cut.tick() - trace.time(i)) * deck.scale(), 0, deck.dwell(i) - 1);
        playback.seek((deck.at(i) + hold + .25) / deck.ticks(), now());
    }

    private Component spool() {
        if (source() != TAKEN) return LABELS[source()];
        return switch (preview().chart.end()) {
            case SPLICE -> Component.translatable("chart.veilmatics.end.splice");
            case HYDRAULIC -> Component.translatable("chart.veilmatics.end.hydraulic");
            case SAMPLE -> text("echo.drill");
            default -> LABELS[source()];
        };
    }

    private int source() { return preview().setting(0, WATER); }
    private int anchor() { return preview().setting(2, 0); }
    private static Component duration(double ticks) {
        return Component.literal(EngineeringUnits.duration(ticks / Electrical.TICKS_PER_SECOND));
    }

    private Playback drive() {
        var tape = switch (source()) {
            case TAKEN -> preview().chart;
            case JAM -> TraceExamples.BELT;
            default -> TraceExamples.WATER;
        };
        int scale = preview().setting(1, 1);
        if (run == null || run.sheet() != tape || run.scale() != scale) {
            run = new Playback(tape, scale);
            if (run.empty()) run = new Playback(TraceExamples.WATER, scale);
            chart = new TraceInk(run, LENGTH, PITCH, 10);
            half = duration(run.ticks() * .5);
            span = duration(run.ticks());
            preview().cycleTicks(run.ticks(), now());
        }
        return run;
    }

    @Override int keyAt(double x, double y) {
        if (y >= 22 && y < 42) {
            if (x >= 32 && x < 84) return SOURCE;
            if (x >= 120 && x < 172) return GEAR;
        }
        if (y >= TOP - 1 && y < TOP - 1 + 4 * PITCH) {
            int row = (int) ((y - TOP + 1) / PITCH);
            if (x >= 4 && x < 35) return LANE + row;
            if (x >= 169 && x < 200) return PIN + row;
        }
        if (y >= 101 && y < 121) {
            if (x >= 5 && x < 33) return BACK;
            if (x >= 171 && x < 199) return AHEAD;
        }
        return -1;
    }

    private int current(double phase) {
        var deck = drive();
        return deck.indexAt((int) (Math.clamp(phase, 0, 1) * deck.ticks()));
    }

    @Override void pressKey(int key) {
        var deck = drive();
        var playback = preview();
        if (key == SOURCE) {
            playback.settingAt(0, (source() + 1) % (playback.chart.blank() ? 2 : 3));
            drive();
            playback.seek(0, now());
            playback.togglePause(now());
        } else if (key == GEAR) {
            playback.settingAt(1, deck.scale() == 4 ? 1 : deck.scale() * 2);
            drive();
        } else if (key >= PIN) {
            playback.settingAt(2, key - PIN);
        } else {
            int lane = key >= LANE ? key - LANE : -1;
            int at = current(playback.frame(now()).phase());
            int step = deck.step(at, lane, key != BACK);
            if (step != at) playback.seek(step == -1 ? 1 : (deck.at(step) + .25) / deck.ticks(), now());
        }
    }

    @Override Component stage(double phase) {
        int i = current(phase);
        return i < 0 ? text("trace.release") : i == 0 ? text("trace.initial")
                : text("trace.step", i, run.sheet().changes());
    }

    @Override Component inspectionLabel(double phase) { return duration(phase * drive().ticks()); }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var deck = drive();
        int at = current(frame.phase());
        int drive = deck.drive(at, anchor());
        int focus = -1;
        for (int i = 0; i < 4; i++) {
            if (overKey(LANE + i)) focus = i;
            if (overKey(PIN + i)) focus = (i - anchor()) & 3;
        }
        ProcessArt.text(g, spool(), 55, 28, 41, overKey(SOURCE) ? GOLD : source() == TAKEN ? MINT : PAPER);
        ProcessArt.text(g, GEARS[Integer.numberOfTrailingZeros(run.scale())], 144, 28, 28, overKey(GEAR) ? GOLD : PAPER);
        int stripe = LEFT + Math.round(frame.phase() * (LENGTH - 1));
        int current = at < 0 ? deck.length() - 1 : at;
        chart.draw(g, LEFT, TOP + 1, focus);
        g.fill(stripe + 1, TOP - 1, stripe + 2, 101, 0x382f1a16);
        g.fill(stripe, TOP - 1, stripe + 1, 101, 0xff96532d);
        g.fill(stripe - 2, 42, stripe + 3, 45, 0xff713925);
        g.fill(stripe - 1, 42, stripe + 2, 44, 0xffffcf70);
        for (int i = 0; i < 4; i++) {
            int colour = TraceInk.light(i);
            int v = deck.sheet().level(current, i);
            int y = TOP + i * PITCH;
            int out = (i + anchor()) & 3;
            int value = Playback.strength(drive, out);
            int top = y + 10 - v * 10 / 15;
            g.fill(stripe - 1, top, stripe + 2, top + 3, 0xff49241b);
            g.fill(stripe, top + 1, stripe + 1, top + 2, colour);
            gauge(g, 11, y, i, v, colour, focus == i, false);
            gauge(g, 179, TOP + PITCH * out, out, value, colour, focus == i, true);
        }
        ProcessArt.text(g, ZERO, 51, 105, 19, 0xff75492b);
        ProcessArt.text(g, half, 101, 105, 42, 0xff75492b);
        ProcessArt.text(g, span, 143, 105, 34, 0xff75492b);
        spindle(g, 19, 110, frame.phase(), false, overKey(BACK));
        spindle(g, 185, 110, frame.phase(), true, overKey(AHEAD));
    }

    private static void gauge(GuiGraphicsExtractor g, int x, int y, int side, int level, int tint,
                              boolean active, boolean right) {
        int rail = right ? 171 : 29;
        int ink = level == 0 ? SILVER : tint;
        if (active) g.fill(x - 5, y, x + 18, y + 12, 0xff285052);
        ProcessArt.text(g, POLES[side], x, y + 2, 9, active ? PAPER : ink);
        ProcessArt.text(g, DIGITS[level], x + 11, y + 2, 11, level > 0 ? PAPER : SILVER);
        g.fill(rail, y + 2, rail + 4, y + 10, 0xff1a262d);
        g.fill(rail + 1, y + 1, rail + 3, y + 3, tint);
        if (level != 0) g.fill(rail + 1, y + 10 - (level * 6 + 14) / 15, rail + 3, y + 10, tint);
    }

    private static void spindle(GuiGraphicsExtractor g, int x, int y, float phase, boolean right, boolean hot) {
        double angle = phase * Math.TAU * (right ? 4 : 3);
        int u = x + (int) Math.round(6 * Math.cos(angle)), v = y + (int) Math.round(6 * Math.sin(angle));
        g.fill(u - 1, v - 1, u + 2, v + 2, hot ? PAPER : 0xff603729);
        g.fill(u, v, u + 1, v + 1, hot ? MINT : 0xff372936);
        for (int i = -2; i <= 2; i++) {
            int d = (right ? 1 : -1) * (1 - Math.abs(i));
            g.fill(x - 1 + d, y + i, x + 1 + d, y + i + 1, hot ? MINT : PAPER);
        }
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (key < 0) return;
        var deck = drive();
        if (key == SOURCE) {
            tip.add(spool());
            tip.add(text(switch (source()) {
                case JAM -> "trace.belt_info";
                case TAKEN -> switch (preview().chart.end()) {
                    case SPLICE -> "trace.cut_info";
                    case HYDRAULIC -> "trace.hydraulic";
                    case SAMPLE -> "echo.practice";
                    default -> "trace.measured_info";
                };
                default -> "trace.water_info";
            }));
            tip.add(text("trace.next"));
        } else if (key == GEAR) {
            tip.add(Component.translatable("deck.veilmatics.gear." + deck.scale()));
            tip.add(text("trace.rate", span));
            if (deck.stretched() > 0)
                tip.add(Component.translatable("deck.veilmatics.stretch", span, deck.stretched()));
        } else if (key == BACK || key == AHEAD) {
            tip.add(text(key == BACK ? "trace.back" : "trace.ahead"));
            tip.add(text("trace.fine"));
        } else {
            int side = key >= PIN ? (key - PIN - anchor()) & 3 : key - LANE;
            int out = (side + anchor()) & 3;
            int i = current(preview().frame(now()).phase());
            int value = Playback.strength(deck.drive(i, anchor()), out);
            tip.add(text("trace.line", POLES[side], POLES[out], value).copy().withColor(TraceInk.light(side) & 0xffffff));
            if (source() != TAKEN) tip.add(SIGNALS[source() * 4 + side]);
            tip.add(text(key >= PIN ? "trace.wire" :
                    deck.step(-1, side, true) < 0 ? "trace.steady" : "trace.follow"));
        }
    }
}
