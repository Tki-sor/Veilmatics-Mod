package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.MINT;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.RED;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.WATER;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.FloatContact;
import io.github.tki_sor.veilmatics.simulation.FloatSweep;
import io.github.tki_sor.veilmatics.simulation.FloatSweep.Sample;
import io.github.tki_sor.veilmatics.simulation.FloatSweep.Stroke;
import io.github.tki_sor.veilmatics.simulation.RelayGear;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// The two switch dogs are separate handles even with just one division
/// between them. The level glass steps through the final millibucket.
final class FloatPlate extends ProcessPlate {
    private static final int GEAR = 1, CONTACT = 2, DROPLET = 3;
    private static final Identifier PARTS = ProcessArt.texture("float_parts");
    private static final Component[] TAGS = IntStream.rangeClosed(0, FloatContact.STOPS)
            .mapToObj(i -> Component.literal(i + " B")).toArray(Component[]::new);
    private static final Component STOPPED = Component.literal("0 W");
    private static final Component NO_FLOW = Component.literal("0 B/s");
    private FloatSweep sweep;
    private List<Line> trace;
    private Component power, flow, level;
    private int displayed = -1;
    private boolean highLane;

    static MachineRecipe lesson() {
        return card(Machine.INTERLOCK, "level", "float.title", List.of(),
                List.of(stack(Port.REAR, ContentRegistry.SURGE_TANK_ITEM.get(), 2),
                        stack(Port.FRONT, ContentRegistry.RELAY_PUMP_ITEM.get(), 1),
                        stack(Port.LEFT, ContentRegistry.FLUID_PIPE_ITEM.get(), 1),
                        stack(Port.TOP, ContentRegistry.FLOAT_SWITCH_ITEM.get(), 1)),
                List.of(), ProcessStats.unpowered(new FloatSweep(FloatContact.FACTORY, RelayGear.BOOST).ticks()),
                text("float.guide"), text("float.bench"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        String[] lines = {"pair", "pump", "pipe", "switch"};
        for (int i = 0; i < lines.length; i++) {
            builder.addSlot(CRAFTING_STATION, 7 + 25 * i, 23).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("float.fit." + lines[i])));
        }
    }

    FloatPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("float.refill"), text("float.protect")), RelayStrip.REEL);
    }

    private FloatSweep rig() {
        int stops = preview().setting(0, FloatContact.FACTORY.code());
        RelayGear gear = RelayGear.at(preview().setting(1, RelayGear.BOOST.ordinal()));
        if (sweep == null || sweep.gear() != gear || (sweep.contact().code() & 255) != stops
                || sweep.contact().inverted() != upgraded()) {
            FloatContact c = FloatContact.decode(stops);
            sweep = new FloatSweep(upgraded() ? c.reverse() : c, gear);
            preview().cycleTicks(sweep.ticks(), now());
            flow = Component.literal(EngineeringUnits.flow(gear.rateMb));
            power = Component.literal(EngineeringUnits.power(gear.powerW));
            trace = pen(sweep);
        }
        return sweep;
    }

    @Override boolean regulator(double x, double y) {
        return y >= 19 && y < 95 && ((x >= 100 && x < 127) || (x >= 171 && x < 203));
    }

    @Override void beginAdjust(double x, double y) {
        highLane = x > 148;
        adjust(x, y);
    }

    @Override void adjust(double x, double y) {
        int notch = (int) Math.round((88 - y) / 4);
        FloatContact next = rig().contact().stop(highLane, notch);
        if (!sweep.contact().equals(next)) {
            preview().settingAt(0, next.code() & 255);
            rig();
        }
    }

    @Override int keyAt(double x, double y) {
        if (y >= 42 && y < 93 && x >= 3 && x < 100) return x >= 70 && y > 55 ? CONTACT : GEAR;
        if (y >= 20 && y < 94 && x >= 127 && x < 171) return DROPLET;
        return -1;
    }

    @Override void pressKey(int key) {
        var rig = rig();
        if (key == GEAR) {
            preview().settingAt(1, rig.gear().next().ordinal());
            rig();
        } else if (key == CONTACT) {
            preview().seek(rig.phase(rig.cutAt()), now());
        } else if (key == DROPLET) {
            boolean last = rig.at(preview().frame(now()).phase()).stroke() == Stroke.LAST_DROP;
            preview().seek(last ? 1 : rig.phase(rig.holdAt()), now());
        }
    }

    @Override Component stage(double phase) {
        return text(switch (rig().at(phase).stroke()) {
            case PUMP -> upgraded() ? "float.shipping" : "float.taking";
            case CUT -> "float.cut";
            case RETURNING -> "float.tap";
            case LAST_DROP -> "float.last";
            case RELEASE -> "float.released";
        });
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var run = rig();
        var s = run.at(frame.phase());
        float tick = frame.phase() * run.ticks();
        drive(g, s, tick);
        glass(g, s);
        for (Line line : trace) g.fill(line.x1, line.y1, line.x2, line.y2, line.ink);
        int x = 11 + Math.round(frame.phase() * 182);
        if (x < 193) g.fill(x + 1, 98, 193, 118, 0x49081821);
        RelayStrip.part(g, x - 4, 96, preview().paused() ? 42 : 32, 31, 9, 24);
    }

    private void drive(GuiGraphicsExtractor g, Sample s, float tick) {
        boolean on = s.stroke() == Stroke.PUMP;
        float turn = Math.min(tick, sweep.cutAt()) / RelayGear.TICKS;
        int angle = (int) (turn * (2 << sweep.gear().ordinal())) & 7;
        int direction = upgraded() ? -1 : 1;
        part(g, 26, 65, (angle * direction & 7) * 16, 0, 15, 15);
        part(g, 49, 65, (2 - angle * direction & 7) * 16, 0, 15, 15);
        var charge = on ? Transmission.Charge.through(upgraded() ? 1 - (turn % 1) : turn % 1, 70, 28)
                : Transmission.Charge.EMPTY;
        charge.across(g, 1, 72, 18, 0);
        charge.across(g, 71, 72, 52, 18);
        part(g, 78, 82, (upgraded() ? 26 : 0) + (on ? 12 : 0), 36, 10, 9);
        if (s.brake()) {
            g.fill(86, 58, 124, 59, RED);
            g.fill(86, 59, 87, 63, RED);
            g.fill(73, 60, 82, 62, 0xffff8c5c);
        }
        part(g, 87, 55, s.brake() ? 69 : 55, 35, 11, 11);
        if (overKey(CONTACT)) g.fill(75, 66, 98, 67, RED);
        if (overKey(GEAR)) g.fill(5, 54, 97, 55, GOLD);
        ProcessArt.text(g, on ? flow : NO_FLOW, 26, 44, 46, on ? WATER : SILVER);
        ProcessArt.text(g, on ? power : STOPPED, 75, 44, 44, on ? GOLD : SILVER);
        // The gear remains readable with the brake applied.
        for (int i = 0; i < 3; i++) g.fill(38 + 5*i, 87, 41 + 5*i, 89, i <= sweep.gear().ordinal() ? GOLD : 0xff3f575e);
    }

    private void glass(GuiGraphicsExtractor g, Sample s) {
        int y = 88 - Math.round(64f * s.measuredMb() / FloatSweep.CAPACITY);
        if (y < 88) {
            g.fill(128, y, 170, 88, 0xff155574);
            g.fill(129, y, 166, Math.min(88, y + 7), 0xff2384a5);
            g.fill(128, y, 170, y + 1, WATER);
            g.fill(130, y + 1, 132, 88, 0xff4291a7);
        }
        int high = sweep.contact().high(), low = sweep.contact().low();
        int a = 88 - 4 * high, b = 88 - 4 * low;
        g.fill(128, a, 171, a + 1, 0xb5ffb964);
        g.fill(128, b, 171, b + 1, 0xb579dec2);
        int bob = Math.clamp(y, 28, 84);
        part(g, 141, bob - 5, s.mark() == FloatContact.HIGH ? 66 : 86, 18, 16, 9);
        part(g, 98, b - 6, 0, 18, 30, 13);
        part(g, 170, a - 6, 32, 18, 30, 13);
        ProcessArt.text(g, TAGS[low], 111, b - 4, 19, adjusting() && !highLane ? PAPER : MINT);
        ProcessArt.text(g, TAGS[high], 186, a - 4, 19, adjusting() && highLane ? PAPER : GOLD);
        if (displayed != s.measuredMb()) {
            displayed = s.measuredMb();
            level = Component.literal(EngineeringUnits.volume(displayed));
        }
        int label = bob < 52 ? 72 : 32;
        g.fill(128, label - 2, 170, label + 10, 0xca0c1c22);
        ProcessArt.text(g, level, 149, label, 39, overKey(DROPLET) ? GOLD : PAPER);
    }

    private record Line(int x1, int y1, int x2, int y2, int ink) {}

    /// Group neighbouring samples once per adjustment, avoiding per-frame
    /// allocations and a draw call per tick on the slow, wide sweep.
    private static List<Line> pen(FloatSweep sweep) {
        var steps = new ArrayList<Line>();
        int left = 11, last = -1;
        for (int x = 11; x <= 193; x++) {
            int amount = sweep.at((x - 11) / 182.0).measuredMb();
            int y = 112 - Math.round(14f * amount / FloatSweep.CAPACITY);
            if (last != -1 && last != y) {
                steps.add(new Line(left, last, x, last + 1, WATER));
                steps.add(new Line(x, Math.min(y,last), x+1, Math.max(y,last)+1, WATER));
                left = x;
            }
            last = y;
        }
        steps.add(new Line(left, last, 194, last+1, WATER));
        int start = 11 + (int) Math.round(182 * sweep.phase(sweep.cutAt()));
        steps.add(new Line(start, 115, 193, 116, RED));
        steps.add(new Line(start, 113, start+1, 117, RED));
        return List.copyOf(steps);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean protect, Ratings ignored) {
        tip.add(text(protect ? "float.out" : "float.in"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var run = rig();
        var sample = run.at(preview().frame(now()).phase());
        if (regulator(x, y) || adjusting()) {
            boolean upper = adjusting() ? highLane : x > 148;
            boolean cut = upper != upgraded();
            int stop = upper ? run.contact().high() : run.contact().low();
            tip.add(text(cut ? "float.stop" : "float.resume", TAGS[stop]));
            tip.add(text("float.drag"));
            return;
        }
        switch (keyAt(x,y)) {
            case GEAR -> {
                tip.add(text("float.rate", flow, power));
                tip.add(text("float.shift", EngineeringUnits.flow(run.gear().next().rateMb)));
            }
            case CONTACT -> {
                tip.add(text(sample.brake() ? "float.trip" : "float.free"));
                tip.add(text("float.jump"));
            }
            case DROPLET -> {
                tip.add(text("float.other", EngineeringUnits.volume(sample.measuredMb()), EngineeringUnits.volume(sample.otherMb())));
                tip.add(text(sample.stroke() == Stroke.LAST_DROP ? "float.drop" : "float.inspection"));
            }
        }
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 128, 64);
    }
}
