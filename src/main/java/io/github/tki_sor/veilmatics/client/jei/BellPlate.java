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
import io.github.tki_sor.veilmatics.simulation.BellDrill;
import io.github.tki_sor.veilmatics.simulation.BellDrill.Answers;
import io.github.tki_sor.veilmatics.simulation.BellDrill.Cause;
import io.github.tki_sor.veilmatics.simulation.BellDrill.Frame;
import io.github.tki_sor.veilmatics.simulation.BellDrill.Limit;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.FirstOut;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// Answer the shutter that actually rose first. An answer is etched into the
/// trace instead of erasing history when the player scrubs back past the trip.
final class BellPlate extends ProcessPlate {
    private static final int CONTACT = 1, WINDOW = 2, ANSWER = 3, REWIND = 4, LINE = 5;
    private static final Identifier PARTS = ProcessArt.texture("bell_parts");
    private static final Cause[] CAUSES = Cause.values();
    private static final Limit[] LIMITS = Limit.values();
    private static final Component[] FAULTS = {text("bell.water"), text("bell.power"),
            text("bell.jam"), text("bell.gap")};
    private static final Component[] SIDES = {text("bell.north"), text("bell.east"),
            text("bell.south"), text("bell.west")};
    private static final Component BEFORE = text("bell.wait"), CLEAR = text("bell.clear"),
            HELD = text("bell.held"), TRAIN = text("bell.auto"), PLAN = text("bell.plan"),
            NOPULSE = text("bell.short");
    private static final int VIOLET = 0xffdea2e2;
    private BellDrill drill;
    private RelayStrip chart;
    private Component limitLabel;
    private int answerWord = -1;

    static MachineRecipe lesson() {
        return card(Machine.INTERLOCK, "first_out", "bell.title", List.of(),
                List.of(stack(Port.REAR, ContentRegistry.LINE_SEMAPHORE_ITEM.get(), 1),
                        stack(Port.FRONT, ContentRegistry.TALLY_COUNTER_ITEM.get(), 1),
                        stack(Port.LEFT, ContentRegistry.GAP_WATCH_ITEM.get(), 1),
                        stack(Port.TOP, ContentRegistry.CALL_BOARD_ITEM.get(), 1)),
                List.of(), ProcessStats.unpowered(BellDrill.TICKS),
                text("bell.drill"), text("bell.trace"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        String[] names = {"post", "tally", "dial", "bell"};
        for (int i = 0; i < names.length; i++) {
            builder.addSlot(CRAFTING_STATION, 7 + 23 * i, 23).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("bell.slot." + names[i])));
        }
    }

    BellPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("bell.trip"), PLAN), RelayStrip.REEL, BellDrill.TICKS);
    }

    private BellDrill rig() {
        var cause = CAUSES[preview().setting(0, 0)];
        var limit = LIMITS[preview().setting(1, 0)];
        int answers = preview().setting(2, 0);
        if (drill == null || drill.cause != cause || drill.limit != limit
                || drill.service != upgraded() || answers != answerWord) {
            answerWord = answers;
            drill = new BellDrill(cause, limit, upgraded(), Answers.decode(answers));
            limitLabel = Component.literal(duration(drill.at(1).watch().limit()));
            chart = new RelayStrip(BellDrill.TICKS, drill::pins);
        }
        return drill;
    }

    private static String duration(int ticks) {
        return EngineeringUnits.duration(Electrical.seconds(ticks));
    }

    private void stopAt(int tick) { preview().seek(BellDrill.phase(tick), now()); }

    @Override int keyAt(double x, double y) {
        if (y < 20 || y >= 95 || x < 2 || x >= 201) return -1;
        if (x >= 128) return ANSWER;
        if (y < 41) return x >= 96 ? REWIND : -1;
        if (x >= 64) return WINDOW;
        return y >= 76 && !upgraded() ? CONTACT : LINE;
    }

    @Override void pressKey(int key) {
        var run = rig();
        var s = run.at(preview().frame(now()).phase());
        switch (key) {
            case CONTACT, WINDOW -> {
                if (key == CONTACT) preview().settingAt(0, run.cause.next().ordinal());
                else preview().settingAt(1, run.limit.next().ordinal());
                preview().settingAt(2, 0);
            }
            case LINE -> {
                int next = s.tick() < BellDrill.CUT ? BellDrill.CUT
                        : s.tick() < run.firstGap() ? run.firstGap()
                        : s.tick() < BellDrill.RETURN + 2 ? BellDrill.RETURN + 2 : 0;
                stopAt(next);
            }
            case ANSWER -> {
                if (s.board().waiting() > 0) {
                    preview().settingAt(2, run.answers.at(s.tick()).code());
                    stopAt(s.tick());
                } else if (run.firstTrip() >= 0) {
                    if (s.tick() >= Math.max(run.firstGap(), run.firstTrip())) preview().settingAt(2, 0);
                    stopAt(Math.max(run.firstGap(), run.firstTrip()));
                } else stopAt(BellDrill.CLEAR - 1);
            }
            case REWIND -> {
                preview().settingAt(2, 0);
                preview().seek(0, now());
                preview().togglePause(now());
            }
        }
    }

    private static Component name(int code) {
        return switch (code) {
            case FirstOut.DRY -> FAULTS[0];
            case FirstOut.DRIVE -> FAULTS[1];
            case FirstOut.JAM -> FAULTS[2];
            case FirstOut.MISSED -> FAULTS[3];
            default -> CLEAR;
        };
    }

    private static Component scenario(Cause cause) {
        return cause == Cause.BELT ? NOPULSE : FAULTS[cause.line()];
    }

    private Component call(Frame s) {
        var board = s.board();
        if (board.waiting() > 0) return name(board.stamp(board.call() - 1));
        if (board.levels() != 0) return HELD;
        return s.tick() < BellDrill.CUT ? BEFORE : CLEAR;
    }

    @Override Component stage(double phase) {
        var s = rig().at(phase);
        if (s.watch().learning()) return text("bell.lesson", s.watch().samples());
        if (s.parked()) return PLAN;
        if (s.answered() > 0) return text("bell.reply");
        if (s.tick() >= BellDrill.RETURN + 2) return text("bell.resume");
        if (s.alarm()) return FAULTS[3];
        if (s.source()) return scenario(drill.cause);
        return s.stopped() ? NOPULSE : text("bell.count");
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var s = rig().at(frame.phase());
        drawBelt(g, s);
        drawWatch(g, s);
        drawBoard(g, s);
        drawRewind(g);
        chart.draw(g, frame.phase(), preview().paused());
        pin(g, drill.answers.first());
        pin(g, drill.answers.second());
    }

    private static void pin(GuiGraphicsExtractor g, int tick) {
        if (tick < 0) return;
        int x = 11 + 182 * tick / BellDrill.TICKS;
        g.fill(x - 1, 97, x + 2, 99, VIOLET);
        g.fill(x, 99, x + 1, 101, VIOLET);
    }

    private void drawBelt(GuiGraphicsExtractor g, Frame s) {
        int t = s.stopped() ? BellDrill.CUT : s.tick();
        int tooth = t % BellDrill.PERIOD;
        for (int i = 0; i < 6; i++) {
            int q = (t / 2 + i) & 3;
            int x = 9 + 9 * i + (q == 0 ? 2 : q == 2 ? -2 : 0);
            int y = 63 + (q == 1 ? 2 : q == 3 ? -2 : 0);
            g.fill(x, y, x + 1, y + 1, overKey(LINE) ? PAPER : GOLD);
        }
        if (!s.stopped() && tooth < BellDrill.PERIOD / 2) {
            part(g, 16 + tooth * 25 / (BellDrill.PERIOD / 2), 51, 0, 89, 13, 7);
        } else if (s.stopped() && !s.parked() && drill.cause == Cause.JAM) {
            part(g, 26, 51, 0, 89, 13, 7);
        }
        int lamp = s.source() ? RED : s.parked() ? VIOLET : 0xff49545b;
        g.fill(7, 48, 12, 53, lamp);
        if (s.source()) {
            g.fill(9, 42, 125, 43, RED);
            g.fill(124, 42, 125, 61, RED);
            g.fill(124, 60, 131, 61, RED);
        }
        part(g, 47, 49, 88 + 5 * (s.total() / 10), 89, 3, 5);
        part(g, 52, 49, 88 + 5 * (s.total() % 10), 89, 3, 5);
        if (s.count()) g.fill(58, 56, 72, 57, MINT);
        ProcessArt.text(g, upgraded() ? PLAN : scenario(drill.cause), 33, 82, 47,
                overKey(CONTACT) ? PAPER : s.parked() ? VIOLET : s.source() ? RED : SILVER);
        if (!upgraded()) g.fill(57, 84, 59, 88, overKey(CONTACT) ? PAPER : GOLD);
    }

    private void drawWatch(GuiGraphicsExtractor g, Frame s) {
        int frame = (int) Math.round(31 * s.deflection());
        part(g, 75, 46, (frame % 16) * 32, (frame / 16) * 32, 32, 32);
        int count = s.watch().learning() ? s.watch().samples() : s.watch().armed() ? 3 : 0;
        for (int i = 0; i < count; i++) {
            g.fill(86 + i * 5, 73, 88 + i * 5, 76, s.alarm() ? RED : MINT);
        }
        if (s.parked()) g.fill(63, 70, 72, 72, VIOLET);
        if (s.alarm()) g.fill(112, 62, 130, 63, GOLD);
        ProcessArt.text(g, s.watch().learning() ? TRAIN : limitLabel, 91, 82, 46,
                overKey(WINDOW) ? PAPER : s.parked() ? VIOLET : s.alarm() ? RED : MINT);
        int key = 82 + drill.limit.ordinal() * 3;
        g.fill(119, key, 122, key + 1, overKey(WINDOW) ? PAPER : GOLD);
    }

    private void drawBoard(GuiGraphicsExtractor g, Frame s) {
        var board = s.board();
        int age = s.tick() - drill.firstTrip();
        int swing = drill.firstTrip() < 0 || age < 0 || age > 6 ? 0 : age < 2 || age > 4 ? 1 : 2;
        part(g, 130, 37, 16 + 20 * swing, 89, 19, 16);
        part(g, 184, 38 + (s.answered() > 0 ? 4 : 0), 140 + 14 * (board.call() != 0 ? 1 : board.levels() != 0 ? 2 : 0), 90, 12, 14);
        for (int i = 0; i < FirstOut.LINES; i++) {
            part(g, 132 + 16 * i, 53, (i + 4 * board.shutter(i)) * 16, 64, 16, 22);
        }
        if (overKey(ANSWER)) g.fill(148, 47, 178, 48, PAPER);
        ProcessArt.text(g, call(s), 163, 82, 60, board.waiting() > 0 ? RED : board.levels() != 0 ? VIOLET : SILVER);
    }

    private void drawRewind(GuiGraphicsExtractor g) {
        int ink = overKey(REWIND) ? PAPER : SILVER;
        for (int x : new int[]{102, 111}) {
            for (int i = 0; i < 5; i++) g.fill(x + i, 30 - i, x + i + 1, 31 + i, ink);
        }
        g.fill(99, 26, 100, 35, ink);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean planned, Ratings ignored) {
        tip.add(text(planned ? "bell.inhibit" : "bell.fault"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var run = rig();
        var s = run.at(preview().frame(now()).phase());
        switch (keyAt(x,y)) {
            case REWIND -> tip.add(text("bell.rewind"));
            case CONTACT -> {
                tip.add(text("bell.next", scenario(run.cause.next())));
                tip.add(text("bell.contact"));
            }
            case LINE -> {
                tip.add(text("bell.received", s.total()));
                tip.add(text("bell.jump"));
            }
            case WINDOW -> {
                if (s.watch().learning()) tip.add(text("bell.lesson", s.watch().samples()));
                else if (s.parked()) tip.add(text("bell.inhibit"));
                else tip.add(text("bell.since", duration(s.watch().elapsed(s.tick())), limitLabel));
                tip.add(text("bell.limit." + run.limit.next().ordinal()));
            }
            case ANSWER -> {
                var board = s.board();
                if (board.call() != 0) {
                    int line = board.call() - 1;
                    tip.add(text("bell.first", SIDES[line], name(board.stamp(line)), board.waiting()));
                    tip.add(text(board.live(line) ? "bell.live" : "bell.off"));
                    tip.add(text("bell.answer"));
                } else if (run.firstTrip() < 0) {
                    tip.add(text(run.service ? "bell.inhibit" : "bell.quiet"));
                } else {
                    if (board.levels() != 0) tip.add(text("bell.silent"));
                    tip.add(text(s.tick() < Math.max(run.firstGap(), run.firstTrip()) ? "bell.focus" : "bell.redo"));
                }
            }
        }
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 512, 128);
    }
}
