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
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.client.CamClip;
import io.github.tki_sor.veilmatics.server.PunchedStripItem;
import io.github.tki_sor.veilmatics.server.WitnessRelayBlock;
import io.github.tki_sor.veilmatics.simulation.CamScore;
import io.github.tki_sor.veilmatics.simulation.InterlockTrace;
import io.github.tki_sor.veilmatics.simulation.Witness;
import io.github.tki_sor.veilmatics.simulation.WitnessTrial;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/// Use the actual punched strip with the actual meter and latch logic.
/// Edits only affect this leaf. Copy to the local clip explicitly to take
/// a corrected drawing to the drum, then confirm at the real machine.
final class WitnessPlate extends ProcessPlate {
    private static final int PULSE = 24, COPY = 25, MODE = 26, SHORTER = 27, LONGER = 28,
            WHY = 29, RESTORE = 30;
    private static final String STRIP = "veilmatics.witness_tape";
    private static final String[] JOBS = {"relay", "drum", "tape"};
    private static final Component[] DIGIT = IntStream.rangeClosed(0, 8)
            .mapToObj(i -> (Component) Component.literal(Integer.toString(i))).toArray(Component[]::new);
    private static final Component PULSE_NAME = text("interlock.pulse"), HOLD_NAME = text("interlock.hold");
    private static final Component ANY = text("witness.any");
    private static final int LEFT = 13, WIDE = 176;
    private static final int[] COLORS = {MINT, GOLD, PAPER, RED};
    private static final Scrubber REEL = new Scrubber() {
        @Override public boolean contains(double x, double y) {
            return x >= 2 && x < 202 && y >= 96 && y < 121;
        }

        @Override public double fraction(double x, double y) { return Math.clamp((x - LEFT) / WIDE, 0, 1); }
    };

    private record Run(int start, int end, int y, int color) {}
    private final List<Run> cuts = new ArrayList<>();
    private WitnessTrial reel;
    private Component window, mode, result;
    private ItemStack paper = ItemStack.EMPTY;

    WitnessPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("witness.normal"), text("witness.cut")), REEL);
    }

    static MachineRecipe lesson() {
        return card(Machine.INTERLOCK, "witness", "witness.title", List.of(), List.of(
                stack(Port.FRONT, ContentRegistry.WITNESS_RELAY_ITEM.get(), 1),
                stack(Port.LEFT, ContentRegistry.CAM_DRUM_ITEM.get(), 1),
                stack(Port.RIGHT, ContentRegistry.PUNCHED_STRIP.get(), 1)),
                List.of(), ProcessStats.unpowered(InterlockTrace.TICKS),
                text("witness.link"), text("witness.edit"), text("witness.loop"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < JOBS.length; i++) {
            var slot = builder.addSlot(CRAFTING_STATION, 4, 23 + 20 * i);
            if (i == 2) slot.setSlotName(STRIP);
            slot.addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("witness." + JOBS[i])));
        }
    }

    void focus(IFocusGroup group) {
        for (var target : group.getAllFocuses()) {
            var tape = target.getTypedValue().getItemStack().orElse(ItemStack.EMPTY);
            if (tape.is(ContentRegistry.PUNCHED_STRIP.get())) {
                seed(PunchedStripItem.read(tape), false, false, false);
                return;
            }
        }
    }

    void seed(CamScore score, boolean fluid, boolean coarse, boolean cut) {
        preview().settingAt(0, score.word());
        preview().settingAt(2, (fluid ? WitnessTrial.WATER : 0) | (coarse ? WitnessTrial.COARSE : 0));
        preview().settingAt(3, score.word());
        selectUpgrade(cut);
    }

    @Override boolean adjustable(IRecipeSlotDrawable slot) {
        return STRIP.equals(slot.getSlotName().orElse(""));
    }

    @Override void displayOrder(IRecipeSlotDrawable slot) {
        if (!ItemStack.matches(paper, slot.getDisplayedItemStack().orElse(ItemStack.EMPTY))) {
            slot.clearDisplayOverrides();
            slot.createDisplayOverrides().add(paper);
        }
    }

    private WitnessTrial film() {
        int word = preview().setting(0, CamScore.SHUTTLE.word());
        int setting = preview().setting(1, Witness.DEFAULT.packed());
        int drive = preview().setting(2, 0);
        if (reel == null || reel.score.word() != word || reel.dial.packed() != setting
                || reel.feed != drive || reel.shut != upgraded()) {
            var score = new CamScore(word);
            var dial = Witness.restore(setting);
            reel = new WitnessTrial(score, dial, drive, upgraded());
            preview().cycleTicks(reel.ticks, now());
            paper = new ItemStack(ContentRegistry.PUNCHED_STRIP.get());
            if (!score.equals(CamScore.SHUTTLE)) paper.set(ContentRegistry.CAM_PATTERN.get(), score);
            mode = WitnessRelayBlock.mode(dial.mode());
            window = dial.mode().timed() ? Component.literal(EngineeringUnits.duration(
                    Electrical.seconds(dial.window()))) : ANY;
            result = reel.fault >= 0 ? text("witness.fault")
                    : text("witness.quantity", reel.end().passed());
            etch();
        }
        return reel;
    }

    // Store one flat run per transition, not four quads per tick per frame.
    private void etch() {
        cuts.clear();
        for (int row = 0; row < COLORS.length; row++) {
            int mask = 1 << row;
            int y = 102 + 5 * row;
            int start = 0, color = COLORS[row];
            boolean high = (reel.at(0).marks() & mask) != 0;
            for (int t = 1; t <= reel.ticks; t++) {
                boolean next = t < reel.ticks && (reel.at(t).marks() & mask) != 0;
                if (t != reel.ticks && next == high) continue;
                int x1 = LEFT + start * WIDE / reel.ticks, x2 = LEFT + t * WIDE / reel.ticks;
                int tint = high ? color : (color & 0xffffff) | 0x60000000;
                cuts.add(new Run(x1, Math.max(x1 + 1, x2), high ? y - 3 : y, tint));
                if (t < reel.ticks) cuts.add(new Run(x2, x2, y - 3, color));
                high = next;
                start = t;
            }
        }
    }

    @Override int keyAt(double x, double y) {
        if (x >= 27 && x < 147 && y >= 21 && y < 67)
            return ((int)x - 27) / 15 + (y < 34 ? 16 : y < 50 ? 0 : 8);
        if (x >= 153 && x < 203 && y >= 21 && y < 68) return y < 55 ? RESTORE : PULSE;
        if (y >= 71 && y < 95) {
            if (x < 23 && y >= 81) return COPY;
            if (x >= 24 && x < 82) return MODE;
            if (x >= 83 && x < 146) return x < 114 ? SHORTER : LONGER;
            if (x >= 148 && x < 202) return WHY;
        }
        return -1;
    }

    @Override void pressKey(int key) {
        var trial = film();
        var score = trial.score;
        if (key == COPY) CamClip.copy(score);
        else if (key == WHY) {
            int tick = trial.nextTripOrRelease(preview().frame(now()).phase());
            preview().seek((tick + .25) / trial.ticks, now());
        } else if (key == MODE) preview().settingAt(1, trial.dial.knob(1).packed());
        else if (key == RESTORE) {
            preview().settingAt(0, preview().setting(3, CamScore.SHUTTLE.word()));
            preview().settingAt(1, Witness.DEFAULT.packed());
        } else if (key == SHORTER || key == LONGER) {
            var dial = trial.dial;
            if (dial.mode().timed()) preview().settingAt(1, Witness.parked(dial.mode(),
                    dial.beats() + (key == SHORTER ? -1 : 1)).packed());
        } else {
            int tooth = key & 7;
            int side = key < 8 ? CamScore.LEFT : CamScore.RIGHT;
            CamScore changed = key == PULSE ? score.togglePulse() : key >= 16 ? score.length(tooth + 1)
                    : score.peg(side, tooth, (score.contacts(tooth) & side) == 0);
            preview().settingAt(0, changed.word());
        }
    }

    @Override Component stage(double phase) {
        var s = film().at(phase);
        return WitnessRelayBlock.action(s.latch(), s.pins());
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var trial = film();
        var point = trial.at(frame.phase());
        var score = trial.score;
        CamClip.draw(g, 4, 81, score, overKey(COPY));
        for (int i = 0; i < CamScore.STEPS; i++) {
            int x = 27 + i * 15;
            boolean active = point.step() == i;
            if (active) g.fill(x, 22, x + 15, 33, 0xff295557);
            ProcessArt.text(g, DIGIT[i + 1], x + 7, 23, 13, overKey(i + 16) || active ? PAPER : SILVER);
            for (int row = 0; row < 2; row++) {
                int y = 34 + 16 * row;
                int pin = 1 << row;
                boolean on = (score.contacts(i) & pin) != 0;
                boolean conductor = active && (point.pins() & pin) != 0;
                int ink = conductor ? PAPER : COLORS[row];
                if (on) {
                    int low = row == 0 ? 0xff237460 : 0xff934626;
                    g.fill(x + 3, y + 4, x + 12, y + 11, low);
                    g.fill(x + 3, y + 2, x + 11, y + 8, ink);
                    g.fill(x + 4, y + 2, x + 10, y + 3, PAPER);
                    g.fill(x + 5, y + 5, x + 9, y + 6, low);
                }
                if (active || overKey(row * 8 + i))
                    g.fill(x + 1, y + 13, x + 13, y + 14, overKey(row * 8 + i) ? PAPER : ink);
            }
            if (i == score.span() - 1) g.fill(x + 13, 22, x + 15, 65, 0xffce7740);
            if (i >= score.span()) g.fill(x, 22, x + 15, 66, 0xad0c171e);
        }

        var latch = point.latch();
        int led = latch.tripped() ? RED : latch.passing() ? MINT : GOLD;
        for (int row = 0; row < 2; row++) {
            int y = 39 + 16 * row;
            if (((point.pins() | latch.first()) & (1 << row)) != 0)
                g.fill(149, y, 159, y + 3, COLORS[row]);
        }
        double fraction = latch.first() != 0 ? (double) latch.left() / latch.window()
                : latch.passing() ? 1.0 : latch.tripped() ? 0.0 : .5;
        double angle = (fraction * 1.44 - .72) * Math.PI;
        for (int i = 1; i <= 11; i++) {
            int x = 178 + (int) Math.round(i * Math.sin(angle));
            int y = 41 - (int) Math.round(i * Math.cos(angle));
            g.fill(x, y, x + 2, y + 2, latch.tripped() ? 0xffac2b1f : 0xff5a311f);
        }
        g.fill(176, 39, 181, 44, 0xff8a4526);
        g.fill(177, 40, 180, 43, led);
        if (overKey(RESTORE)) g.fill(169, 52, 187, 53, 0xffa06536);
        ProcessArt.text(g, score.pulsed() ? PULSE_NAME : HOLD_NAME,
                178, 57, 23, overKey(PULSE) ? PAPER : MINT);
        ProcessArt.text(g, mode, 53, 78, 51, overKey(MODE) ? PAPER : MINT);
        if (overKey(MODE)) g.fill(27, 88, 80, 89, MINT);
        boolean timed = trial.dial.mode().timed();
        boolean hot = timed && (overKey(SHORTER) || overKey(LONGER));
        ProcessArt.text(g, window, 113, 75, 42, !timed ? SILVER : hot ? PAPER : GOLD);
        if (hot) {
            int x = overKey(SHORTER) ? 84 : 136;
            g.fill(x, 86, x + 8, 87, GOLD);
        }
        if (latch.first() != 0)
            g.fill(89, 89, 89 + (int) Math.ceil(49 * fraction), 90, COLORS[latch.first() - 1]);
        // Far-right ticket is the result of playing the whole strip. The
        // moving needle, contact strips and trace indicate this instant.
        int tint = trial.fault >= 0 ? RED : trial.end().passed() > 0 ? MINT : SILVER;
        ProcessArt.text(g, result, 175, 78, 45, overKey(WHY) ? PAPER : tint);
        if (overKey(WHY)) g.fill(151, 88, 199, 89, tint);

        for (var cut : cuts) {
            if (cut.start == cut.end) g.fill(cut.start, cut.y, cut.start + 1, cut.y + 4, cut.color);
            else g.fill(cut.start, cut.y, cut.end, cut.y + 1, cut.color);
        }
        if (trial.fault >= 0) {
            int first = LEFT + trial.fault * WIDE / trial.ticks;
            g.fill(first, 98, first + 1, 118, 0x95e75f48);
            g.fill(first - 1, 97, first + 2, 99, RED);
        }
        int x = LEFT + (int) (WIDE * frame.phase());
        if (x < LEFT + WIDE) g.fill(x + 1, 98, LEFT + WIDE, 119, 0x40081821);
        RelayStrip.part(g, x - 4, 96, preview().paused() ? 42 : 32, 31, 9, 24);
    }

    private static String seconds(int ticks) { return EngineeringUnits.duration(Electrical.seconds(ticks)); }

    @Override void describeMode(ITooltipBuilder tip, boolean cut, Ratings ignored) {
        tip.add(text(cut ? "witness.block" : "witness.flow"));
        tip.add(text("witness.loop"));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var point = film().at(phase);
        tip.add(point.step() < 0 ? text("witness.before") : text("witness.now", point.step() + 1, point.passed()));
        tip.add(text("witness.channels"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var trial = film();
        var score = trial.score;
        var dial = trial.dial;
        int key = keyAt(x, y);
        if (key == COPY) {
            tip.add(text(CamClip.matches(score) ? "interlock.clip_same" : "interlock.clip"));
            tip.add(text("interlock.clip_read"));
        } else if (key == RESTORE) {
            tip.add(text("witness.restore"));
            tip.add(text("witness.origin." + trial.feed));
        } else if (key == PULSE) {
            tip.add(text(score.pulsed() ? "interlock.short" : "interlock.long"));
        } else if (key == MODE) {
            tip.add(mode);
            tip.add(text("witness.mode." + dial.mode().ordinal()));
            tip.add(text("witness.next", WitnessRelayBlock.mode(dial.knob(1).mode())));
        } else if (key == SHORTER || key == LONGER) {
            if (!dial.mode().timed()) tip.add(text("witness.direct"));
            else {
                tip.add(text("witness.timeout", dial.beats(), window));
                tip.add(text("witness.dial", seconds(Witness.STEP)));
            }
        } else if (key == WHY) {
            if (trial.fault >= 0) {
                tip.add(text("witness.first", seconds(trial.fault),
                        WitnessRelayBlock.reason(trial.end().latch().trip())));
                tip.add(text("witness.fix." + trial.end().latch().trip().ordinal()));
                tip.add(text("witness.locate"));
            } else {
                tip.add(text("witness.passed", trial.end().passed()));
                tip.add(text(trial.end().passed() == 0 ? "witness.no" : "witness.seek"));
            }
            tip.add(text("witness.reset"));
        } else if (key >= 16) {
            tip.add(text("interlock.stop", (key & 7) + 1));
            tip.add(text("interlock.span", score.span()));
        } else if (key >= 0) {
            int step = key & 7, side = key < 8 ? CamScore.LEFT : CamScore.RIGHT;
            tip.add(text("interlock.peg", text(key < 8 ? "interlock.jade" : "interlock.brass"), step + 1,
                    text((score.contacts(step) & side) == 0 ? "interlock.raise" : "interlock.lower")));
            if (step >= score.span()) tip.add(text("interlock.parked"));
        }
    }
}
