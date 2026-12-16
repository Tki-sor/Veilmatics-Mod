package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.MINT;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.RED;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PairRig;
import io.github.tki_sor.veilmatics.simulation.RelayGear;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// Two independent receipts of different kinds. Slide either quota and
/// watch the brake change hands. The folded slip carries this exact exercise
/// to the four-pen playback bench, rather than opening a generic chart.
final class BalancePlate extends ProcessPlate {
    private static final Identifier TRACE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "interlock/trace");
    private static final int[] CENTERS = {15, 41, 102, 163, 189};
    private static final String[] DEVICES = {"pump", "meter", "scale", "tally", "chute"};
    private static final int ROLL = 8, CLEAR = 16, RESET = 32;
    private static final int TRACK = 6, Y = 106;
    private static final Component[] DOSES = IntStream.range(0, 42)
            .mapToObj(x -> Component.literal(x * 250 + " mB")).toArray(Component[]::new);
    private static final Component[] PIECES = IntStream.range(0, 16)
            .mapToObj(x -> Component.literal("×" + x)).toArray(Component[]::new);
    private static final Component[] KITS = IntStream.range(0, 16)
            .mapToObj(x -> text("balance.kits", x)).toArray(Component[]::new);
    private static final Scrubber SEEK = new Scrubber() {
        @Override public boolean contains(double x, double y) { return x >= 4 && x < 169 && y >= 103 && y < 120; }
        @Override public double fraction(double x, double y) {
            return Math.clamp((x - TRACK) / (PairRig.TICKS - 1.0), 0, 1);
        }
    };

    private PairRig trial;
    private int signature = -1;
    private boolean changingA;
    private Component left, right;

    BalancePlate(MachineRecipe recipe) {
        super(recipe, new Modes(rate(RelayGear.LINE), rate(RelayGear.BOOST)), SEEK);
    }

    private static Component rate(RelayGear gear) {
        return Component.literal(EngineeringUnits.power(gear.powerW));
    }

    static MachineRecipe lesson() {
        return card(Machine.INTERLOCK, "balance", "balance.title", List.of(), List.of(
                stack(Port.LEFT, ContentRegistry.RELAY_PUMP_ITEM.get(), 1),
                stack(Port.REAR, ContentRegistry.DOSE_METER_ITEM.get(), 1),
                stack(Port.TOP, ContentRegistry.RATIO_BALANCE_ITEM.get(), 1),
                stack(Port.FRONT, ContentRegistry.TALLY_COUNTER_ITEM.get(), 1),
                stack(Port.RIGHT, ContentRegistry.CHUTE_ITEM.get(), 1)),
                List.of(), ProcessStats.unpowered(PairRig.TICKS),
                text("balance.tags"), text("balance.brakes"), text("balance.spare"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < CENTERS.length; i++)
            builder.addSlot(CRAFTING_STATION, CENTERS[i] - 8, 23)
                    .addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("balance." + DEVICES[i])));
    }

    private int a() { return preview().setting(0, 3); }
    private int b() { return preview().setting(1, 2); }
    private int stops() { return preview().setting(2, 0); }

    private PairRig rig() {
        int stamp = a() | b() << 4 | stops() << 8 | (upgraded() ? 1 << 12 : 0);
        if (stamp != signature) {
            trial = new PairRig(a(), b(), upgraded(), stops());
            signature = stamp;
            left = DOSES[a()];
            right = PIECES[b()];
        }
        return trial;
    }

    @Override int keyAt(double x, double y) {
        if (x >= 170 && x < 201 && y >= 103 && y < 121) return ROLL;
        if (y >= 43 && y < 80 && x >= 4 && x < 56) return PairRig.WET;
        if (y >= 43 && y < 80 && x >= 148 && x < 201) return PairRig.PARTS;
        if (x >= 87 && x < 117 && y >= 43 && y < 86) return PairRig.PARK;
        if (x >= 77 && x < 127 && y >= 87 && y < 103) return RESET;
        if (x >= 115 && x < 149 && y >= 22 && y < 41) return CLEAR;
        return -1;
    }

    @Override void pressKey(int key) {
        if (key == ROLL) {
            var tape = rig().strip();
            int t = rig().at(preview().frame(now()).phase()).tick();
            var cut = new TraceLookup.Cue(tape, tape.indexAt(t), t, true);
            ProcessJournal.fromChart(cut, () -> MachineBook.open(TRACE, page -> {
                if (page instanceof TracePlate bench) bench.cue(cut);
            }));
        } else if (key == RESET) {
            preview().seek(0, now());
        } else if (key == CLEAR) preview().settingAt(2, 0);
        else preview().settingAt(2, stops() ^ key);
    }

    @Override boolean regulator(double x, double y) {
        return y >= 80 && y < 103 && (x >= 4 && x < 57 || x >= 148 && x < 201);
    }

    @Override void beginAdjust(double x, double y) {
        changingA = x < 102;
        adjust(x, y);
    }

    @Override void adjust(double x, double y) {
        int start = changingA ? 9 : 153;
        preview().settingAt(changingA ? 0 : 1, 1 + Math.clamp((int)Math.round((x - start) / 6), 0, 7));
    }

    @Override Component stage(double phase) {
        var f = rig().at(phase);
        if (f.striker()) return text("balance.strike");
        if ((f.stopped() & PairRig.PARK) != 0) return text("balance.park");
        if (f.brakes() == 1) return text("balance.wait_items");
        if (f.brakes() == 2) return text("balance.wait_water");
        return text("balance.collect");
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var f = rig().at(frame.phase());
        int connection = f.striker() ? PAPER : SILVER;
        ProcessArt.text(g, text("balance.total"), 72, 28, 36, SILVER);
        ProcessArt.text(g, text("balance.restore"), 132, 28, 33, overKey(CLEAR) ? GOLD : stops() == 0 ? SILVER : RED);
        ProcessArt.text(g, DOSES[f.water() / 250], 30, 46, 46, f.left() ? PAPER : MINT);
        ProcessArt.text(g, PIECES[f.parts()], 174, 46, 46, f.right() ? PAPER : GOLD);
        line(g, f, true);
        line(g, f, false);
        wheel(g, 9, a(), MINT, left);
        wheel(g, 153, b(), GOLD, right);
        scale(g, f);
        ProcessArt.text(g, KITS[(int) f.stock().sets()], 102, 91, 42, overKey(RESET) ? GOLD : connection);
        record(g, f);
    }

    private void line(GuiGraphicsExtractor g, PairRig.Frame f, boolean water) {
        int side = water ? PairRig.WET : PairRig.PARTS;
        int x = water ? 7 : 151;
        int color = water ? MINT : GOLD;
        boolean supplied = !f.held(side);
        boolean brake = (f.brakes() & side) != 0;
        boolean contact = water ? f.left() : f.right();
        int period = water ? RelayGear.TICKS : PairRig.BEAT;
        int offset = supplied ? f.tick() % period * 10 / period : 0;
        for (int i = 0; i < 3; i++) {
            int u = x + 6 + 10 * i + (water ? offset : 9 - offset);
            if (water && !supplied) {
                if (brake) g.fill(x+7,61,x+39,64,0xff255167);
                break;
            }
            if (water) {
                g.fill(u,60,u+4,65,0xff287991);
                g.fill(u,60,u+2,63,0xff94e6eb);
            } else {
                g.fill(u,59,u+5,64,supplied ? 0xffbc673d : 0xff44434a);
                g.fill(u,59,u+4,60,supplied ? 0xffeebb7b : 0xff747075);
            }
        }
        int gate = water ? x + 37 : x + 6;
        if (!supplied) {
            g.fill(gate-2,54,gate+3,68,0xff3b3130);
            g.fill(gate-1,55,gate+2,66,RED);
        }
        int wire = water ? 53 : 143;
        g.fill(wire,60,wire+8,62,contact ? color : 0xff344953);
        if (brake) g.fill(water ? 54 : 129,46,water ? 75 : 152,47,RED);
        ProcessArt.text(g, text(brake ? "balance.hold" : !supplied ? "balance.off" : water
                ? "balance.flow" : "balance.feed"), x+23, 70, 46, supplied ? SILVER : RED);
        if (overKey(side) || (stops() & side) != 0)
            g.fill(x+3,79,x+43,80,(stops() & side) != 0 ? RED : color);
    }

    private static void wheel(GuiGraphicsExtractor g, int x, int quota, int color, Component goal) {
        int center = x + 6 * (quota - 1);
        g.fill(center-2,89,center+3,93,0xff23393e);
        g.fill(center-1,89,center+2,93,color);
        g.fill(center-2,100,center+3,101,color);
        ProcessArt.text(g, goal, x+21, 80, 40, color);
    }

    private void scale(GuiGraphicsExtractor g, PairRig.Frame f) {
        var counts = f.stock();
        int rise = (int)Math.round(8 * counts.tilt());
        for (int dx = -29; dx <= 29; dx++) {
            int y = 58 - (int)Math.round(dx * rise / 29.0);
            g.fill(102+dx,y,103+dx,y+5,0xff8b4728);
            g.fill(102+dx,y,103+dx,y+2,GOLD);
        }
        pan(g, 73, 60+rise, counts.creditA(), a(), MINT, 0xff288575);
        pan(g, 131, 60-rise, counts.creditB(), b(), GOLD, 0xffbd6537);
        int crown = (f.stopped() & PairRig.PARK) != 0 ? RED : overKey(PairRig.PARK) || f.striker() ? PAPER : GOLD;
        int y = f.striker() ? 41 : 44;
        g.fill(100,y,104,55,0xff9c5437);
        g.fill(97,y,107,y+4,crown);
        g.fill(97,55,107,65,0xff2c4955);
        g.fill(98,56,106,64,0xff8b5d3d);
        g.fill(99,57,105,63,crown);
        g.fill(101,58,103,62,0xff6b3c27);
        if ((stops() & PairRig.PARK) != 0) g.fill(97,81,107,83,RED);
    }

    private static void pan(GuiGraphicsExtractor g, int x, int y, int credit, int quota, int bright, int shadow) {
        g.fill(x-7,y,x+7,y+2,bright);
        g.fill(x-7,y+2,x-6,y+13,SILVER);
        g.fill(x+6,y+2,x+7,y+13,SILVER);
        int fill = credit == 0 ? 0 : Math.max(1, credit * 9 / quota);
        if (fill != 0) {
            g.fill(x-5,y+13-fill,x+5,y+13,shadow);
            g.fill(x-5,y+13-fill,x+5,y+14-fill,bright);
        }
        g.fill(x-9,y+13,x+9,y+16,shadow);
        g.fill(x-9,y+13,x+9,y+14,bright);
        g.fill(x-6,y+16,x+6,y+18,0xff365461);
    }

    private void record(GuiGraphicsExtractor g, PairRig.Frame f) {
        if (stops() != 0) g.fill(TRACK+PairRig.OFF,104,TRACK+PairRig.ON,120,0x50643a32);
        var tape = rig().strip();
        for (int i = 0; i <= tape.changes(); i++) {
            int left = TRACK + tape.time(i), right = TRACK + (i == tape.changes() ? tape.ticks() : tape.time(i+1));
            int lines = tape.levels(i);
            if ((lines & 15) != 0) g.fill(left,Y,right,Y+2,MINT);
            if ((lines & 240) != 0) g.fill(left,Y+3,right,Y+5,GOLD);
            if ((lines & 3840) != 0) g.fill(left,Y+6,right,Y+8,PAPER);
            if ((lines >>> 12) != 0) g.fill(left,Y+9,right,Y+11,RED);
        }
        g.fill(TRACK+f.tick(),104,TRACK+f.tick()+1,119,PAPER);
        if (overKey(ROLL)) g.fill(172,119,197,120,PAPER);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean boost, Ratings readings) {
        tip.add(text(boost ? "balance.boost" : "balance.normal"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x,y);
        if (key == ROLL) {
            tip.add(text("balance.plot"));
            tip.add(text("balance.pens"));
        } else if (key == RESET) tip.add(text("balance.rewind"));
        else if (key == CLEAR) tip.add(text("balance.rescue"));
        else if (key == PairRig.WET || key == PairRig.PARTS || key == PairRig.PARK) {
            tip.add(text(key == PairRig.PARK ? "balance.parking" : key == PairRig.WET ? "balance.cut" : "balance.jam"));
            tip.add(text((stops() & key) != 0 ? "balance.reconnect" : "balance.interrupt"));
        } else if (regulator(x,y)) {
            tip.add(text(x < 102 ? "balance.wet" : "balance.dry", x < 102 ? a() : b()));
            tip.add(text("balance.knob"));
        } else if (y >= 42 && y <= 87) {
            var f = rig().at(preview().frame(now()).phase());
            tip.add(text("balance.read", f.stock().a(), a(), f.stock().b(), b(), f.waiting()));
            tip.add(text("balance.spare"));
        }
    }
}
