package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.RelayStrip.part;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.MINT;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.RED;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.WATER;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.CamClip;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.simulation.CamScore;
import io.github.tki_sor.veilmatics.simulation.InterlockTrace;
import io.github.tki_sor.veilmatics.simulation.InterlockTrace.Sample;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// A reversible wiring bench, not a production recipe. The two lamps are normally
/// on: a raised cam closes its contact, which cuts the light on the same side.
final class InterlockPlate extends ProcessPlate {
    private static final int CUT = 24, STRIKE = 25, CLEAR = 26, JADE = 27, BRASS = 28, CLIP = 29;
    private static final int CHECK = 30;
    private static final Component LINK = text("witness.link_name");
    private static final int[] X = {7, 48, 89, 176};
    private static final int[] SIDE = {CamScore.LEFT, CamScore.RIGHT};
    private static final Component HOLD = text("interlock.hold"), PULSE = text("interlock.pulse");
    private static final Component[] DIGITS = IntStream.rangeClosed(0, 8)
            .mapToObj(n -> Component.literal(Integer.toString(n))).toArray(Component[]::new);
    private static final Component[] LITRES = IntStream.rangeClosed(0, 4)
            .mapToObj(n -> Component.literal(n + " B")).toArray(Component[]::new);
    private final boolean fluid;
    private InterlockTrace run;
    private RelayStrip strip;

    static List<MachineRecipe> recipes() {
        return List.of(sample(false), sample(true), FloatPlate.lesson(), ShuttlePlate.lesson(), BellPlate.lesson(),
                TracePlate.lesson(), EchoPlate.lesson(), BalancePlate.lesson(), ShiftPlate.lesson(), LotPlate.lesson(),
                WitnessPlate.lesson(), GalleryPlate.lesson(), LevelPlate.lesson(), VanePlate.lesson(), YokePlate.lesson());
    }

    private static MachineRecipe sample(boolean fluid) {
        String title = fluid ? "metered_water" : "counted_parts";
        return card(Machine.INTERLOCK, title, "interlock." + title, List.of(),
                List.of(stack(Port.REAR, fluid ? ContentRegistry.FLUID_PIPE_ITEM.get() : ContentRegistry.BELT_ITEM.get(), 1),
                        stack(Port.FRONT, fluid ? ContentRegistry.DOSE_METER_ITEM.get() : ContentRegistry.TALLY_COUNTER_ITEM.get(), 1),
                        stack(Port.TOP, ContentRegistry.CAM_DRUM_ITEM.get(), 1),
                        stack(Port.LEFT, ContentRegistry.WORK_LAMP_ITEM.get(), 2)),
                List.of(), ProcessStats.unpowered(InterlockTrace.TICKS),
                text("interlock.exercise"), text("interlock.read"));
    }

    private static boolean water(MachineRecipe recipe) {
        return recipe.id().getPath().equals("interlock/metered_water");
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        String[] lines = water(recipe) ? new String[]{"pipe", "gauge", "drum", "lamp"}
                : new String[]{"belt", "dial", "drum", "lamp"};
        for (int i = 0; i < X.length; i++) {
            builder.addSlot(CRAFTING_STATION, X[i], 23).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("interlock.fit." + lines[i])));
        }
    }

    InterlockPlate(MachineRecipe recipe) {
        super(recipe, water(recipe)
                ? new Modes(Component.literal("250 mB"), Component.literal("1 B"))
                : new Modes(text("interlock.one"), text("interlock.two")), RelayStrip.REEL);
        fluid = water(recipe);
    }

    void seed(CamScore drawing) { preview().settingAt(0, drawing.word()); }

    private InterlockTrace trace() {
        int word = preview().setting(0, CamScore.SHUTTLE.word());
        boolean cut = preview().setting(1, 0) != 0;
        if (run == null || run.score.word() != word || run.coarse != upgraded() || run.cut != cut) {
            run = new InterlockTrace(new CamScore(word), fluid, upgraded(), cut);
            strip = new RelayStrip(InterlockTrace.TICKS, t -> run.tick(t).pins());
        }
        return run;
    }

    @Override int keyAt(double x, double y) {
        if (y >= 21 && y <= 40) {
            if (x >= 25 && x < 44) return CUT;
            if (x >= 67 && x < 85) return CLIP;
            if (x >= 111 && x < 150) return STRIKE;
            if (x >= 151 && x < 169) return CLEAR;
        }
        if (x >= 85 && x < 157 && y >= 43 && y < 84) {
            int column = ((int) x - 85) / 9;
            return column + (y < 53 ? 16 : y < 68 ? 0 : 8);
        }
        if (x >= 165 && x < 202 && y >= 85 && y < 96) return CHECK;
        if (x >= 173 && x < 200 && y >= 50 && y < 85) return y < 68 ? JADE : BRASS;
        return -1;
    }

    @Override void pressKey(int key) {
        var score = trace().score;
        if (key == CHECK) {
            MachineBook.open(Machine.INTERLOCK.recipeId("witness"), page -> {
                if (page instanceof WitnessPlate relay) relay.seed(score, fluid, upgraded(), run.cut);
            });
            return;
        }
        if (key == CUT) {
            preview().settingAt(1, run.cut ? 0 : 1);
        } else if (key == CLIP) {
            CamClip.copy(score);
        } else if (key == CLEAR) {
            preview().settingAt(0, CamScore.SHUTTLE.word());
            preview().settingAt(1, 0);
        } else if (key == JADE || key == BRASS) {
            int target = nextChange(key == JADE ? CamScore.LEFT : CamScore.RIGHT);
            if (target >= 0) preview().seek((target + .25) / InterlockTrace.TICKS, now());
        } else {
            int tooth = key & 7;
            int side = key < 8 ? CamScore.LEFT : CamScore.RIGHT;
            CamScore next = key == STRIKE ? score.togglePulse() : key >= 16 ? score.length(tooth + 1)
                    : score.peg(side, tooth, (score.contacts(tooth) & side) == 0);
            preview().settingAt(0, next.word());
        }
    }

    private int nextChange(int side) {
        int start = run.at(preview().frame(now()).phase()).tick();
        for (int offset = 1; offset <= InterlockTrace.TICKS; offset++) {
            int t = (start + offset) % InterlockTrace.TICKS;
            if (t > 0 && run.tick(t).lit(side) != run.tick(t - 1).lit(side)) return t;
        }
        return -1;
    }

    @Override Component stage(double phase) {
        Sample s = trace().at(phase);
        if (s.blocked()) return text(fluid ? "interlock.no_water" : "interlock.no_parts");
        if (s.delivered()) return text(fluid ? "interlock.filled" : "interlock.received");
        if (s.moving()) return text("interlock.turn", s.step() + 1);
        if (s.clock()) return text("interlock.edge");
        if (s.waiting() > 0) return text("interlock.remaining", s.waiting());
        if (s.step() < 0) return text("interlock.wait");
        return text("interlock.at", s.step() + 1);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var trial = trace();
        var s = trial.at(frame.phase());
        double t = frame.phase() * InterlockTrace.TICKS;
        feed(g, t, s);
        meter(g, s);
        shaft(g, s);
        CamClip.draw(g, 68, 24, trial.score, overKey(CLIP));
        for (int i = 0; i < 2; i++) {
            boolean lit = s.lit(SIDE[i]);
            int y = i == 0 ? 59 : 76;
            if (!lit) g.fill(163, y - 1, 176, y + 1, i == 0 ? MINT : GOLD);
            part(g, 175, y - 8, 50 * i + (lit ? 25 : 0), 0, 22, 16);
            if (overKey(i == 0 ? JADE : BRASS)) line(g, 177, y + 7, 18);
        }
        g.fill(166, 87, 169, 89, 0xff68d4b9);
        g.fill(166, 91, 169, 93, GOLD);
        ProcessArt.text(g, LINK, 186, 86, 31, overKey(CHECK) ? PAPER : SILVER);
        strip.draw(g, frame.phase(), preview().paused());
    }

    private void feed(GuiGraphicsExtractor g, double t, Sample s) {
        int beat = InterlockTrace.INTERVAL;
        part(g, 28, run.cut ? 30 : 25, run.cut ? 55 : 39, 17, 13, 7);
        if (overKey(CUT)) line(g, 28, 39, 13);
        if (fluid) {
            // Every full stroke is one bucket even on the four-beat setting.
            double distance = (t + beat) % (2 * beat);
            var water = s.blocked() ? Transmission.Charge.EMPTY
                    : Transmission.Charge.through((distance - 2 * beat + 13) / 13, 40, 20);
            water.across(g, 1, 64, 40, 0);
            Transmission.collar(g, 5, 64);
            Transmission.collar(g, 37, 64);
        } else {
            boolean held = run.cut && t >= InterlockTrace.CLOSED && t < InterlockTrace.OPEN + beat / 2;
            double travel = (t % beat) / (beat / 2) - 1;
            if (held) travel = s.blocked() ? Math.min(.43, (t - InterlockTrace.CLOSED) / (beat / 2))
                    : .43 + .57 * (t - InterlockTrace.OPEN) / (beat / 2);
            Transmission.belt(g, 1, 60, 40, s.blocked() ? 0 : (int) t, false);
            if (travel >= 0 && t < InterlockTrace.TICKS) {
                part(g, 2 + (int) (26 * travel), 55, 0, 31, 12, 7);
            }
        }
        part(g, 19, s.blocked() ? 60 : 51, s.blocked() ? 89 : 72, 17, 13, 6);
    }

    private void meter(GuiGraphicsExtractor g, Sample s) {
        Component total = fluid ? LITRES[s.total() / 1000] : DIGITS[s.total()];
        ProcessArt.text(g, total, 56, 49, 22, fluid ? WATER : PAPER);
        int turns = fluid ? s.total() / 1000 * (upgraded() ? 1 : 4) - s.waiting() : s.total();
        part(g, 53, 63, 52 + 10 * (turns % 4), 45, 7, 7);
        if (s.clock()) g.fill(72, 64, 81, 66, RED);
        ProcessArt.text(g, fluid ? text("interlock.queue", s.waiting())
                : text("interlock.teeth", s.tooth(), upgraded() ? 2 : 1), 38, 81, 69, s.blocked() ? RED : SILVER);
    }

    private void shaft(GuiGraphicsExtractor g, Sample s) {
        CamScore drawing = run.score;
        part(g, 114, 27, drawing.pulsed() ? 85 : 68, 31, 14, 7);
        ProcessArt.text(g, drawing.pulsed() ? PULSE : HOLD, 137, 26, 17, overKey(STRIKE) ? PAPER : SILVER);
        part(g, 154, 26, 54, 31, 11, 9);
        if (overKey(CLEAR)) line(g, 154, 38, 12);
        if (overKey(STRIKE)) line(g, 113, 38, 34);
        for (int i = 0; i < 8; i++) {
            int x = 86 + 9 * i;
            if (overKey(16 + i)) line(g, x, 52, 7);
            for (int row = 0; row < 2; row++) {
                int y = 55 + row * 15;
                boolean raised = (drawing.contacts(i) & SIDE[row]) != 0;
                part(g, x, y, 18 * row + (raised ? 9 : 0), 17, 7, 10);
                if (overKey(row * 8 + i)) line(g, x, y + 10, 7);
            }
        }
        if (drawing.span() < 8) {
            int stop = 85 + 9 * drawing.span();
            g.fill(stop, 45, 157, 85, 0xa90c171e);
            g.fill(stop - 1, 44, stop, 85, 0xffcf7955);
        }
        if (s.step() >= 0) part(g, 85 + 9 * s.step(), 49, 16, 31, 10, 39);
    }

    private static void line(GuiGraphicsExtractor g, int x, int y, int width) {
        g.fill(x, y, x + width, y + 1, GOLD);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean coarse, Ratings ignored) {
        tip.add(fluid ? text(coarse ? "interlock.bucket" : "interlock.split")
                : text("interlock.gear", coarse ? 2 : 1));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var drawing = trace().score;
        int key = keyAt(x, y);
        if (key == CHECK) {
            tip.add(text("witness.link_tip"));
            return;
        }
        if (key == CUT) {
            tip.add(text(run.cut ? "interlock.restore" : fluid ? "interlock.dry" : "interlock.jam"));
            tip.add(text("interlock.none"));
        } else if (key == CLIP) {
            tip.add(text(CamClip.matches(drawing) ? "interlock.clip_same" : "interlock.clip"));
            tip.add(text("interlock.clip_read"));
        } else if (key == STRIKE) {
            tip.add(text(drawing.pulsed() ? "interlock.short" : "interlock.long"));
        } else if (key == CLEAR) {
            tip.add(text("interlock.reset"));
        } else if (key == JADE || key == BRASS) {
            int side = key == JADE ? CamScore.LEFT : CamScore.RIGHT;
            tip.add(text("interlock.fit.lamp"));
            tip.add(text(nextChange(side) >= 0 ? "interlock.seek" : "interlock.fixed"));
        } else if (key >= 16) {
            tip.add(text("interlock.stop", (key & 7) + 1));
            tip.add(text("interlock.span", drawing.span()));
        } else if (key >= 0) {
            int i = key & 7, side = key < 8 ? CamScore.LEFT : CamScore.RIGHT;
            tip.add(text("interlock.peg", text(key < 8 ? "interlock.jade" : "interlock.brass"), i + 1,
                    text((drawing.contacts(i) & side) == 0 ? "interlock.raise" : "interlock.lower")));
            if (i >= drawing.span()) tip.add(text("interlock.parked"));
        } else if (y >= 43 && y < 94 && x < 80) {
            tip.add(text(fluid ? "interlock.fit.gauge" : "interlock.fit.dial"));
        }
    }
}
