package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.LoaderTrial.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.simulation.CableFeed;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.LoaderTrial;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// One order is followed from tray to basket to belt. A second pass over
/// the time ruler is a replay, never another transfer from an inventory.
final class LoaderPlate extends ProcessPlate {
    private static final Identifier PARTS = texture("ropeway_parts");
    private static final String[] PORTS = {"tray", "station", "belt"};
    private static final int LOCK = 4, LAST = 5, AGAIN = 6;
    private static final int SLIDE = 68, RANGE = 130;
    private static final int PANEL = 0xff1b3440, PLATE = 0xff253f49, EDGE = 0xff4b6670;
    private static final LoaderTrial FIRST = new LoaderTrial(2, false, false);
    private static final LoaderTrial QUICK = new LoaderTrial(2, true, false);
    private static final Component[] NUM = IntStream.rangeClosed(0, ORDER)
            .mapToObj(i -> (Component) Component.literal(Integer.toString(i))).toArray(Component[]::new);
    private static final Component[] BUTTON = {note("lock"), note("last"), note("again")};
    private static final int[] X = {4, 24, 44, 64, 84, 123, 162, 202};
    private final LoaderTrial[] cache = new LoaderTrial[16];
    private int lastTick = -1, lastJ = -1;
    private Component clock = Component.empty(), energy = Component.empty();

    private static Component note(String key, Object... args) {
        return MachineRecipe.text("loader." + key, args);
    }

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "cable_feed", "loader.title", List.of(),
                List.of(stack(Port.REAR, ROPE_LOADER_ITEM.get(), 2), stack(Port.LEFT, ROPEWAY_STATION_ITEM.get(), 2),
                        stack(Port.RIGHT, BELT_ITEM.get(), 2)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN, FIRST.joules(), FIRST.ticks(), QUICK.ticks()),
                note("intro"), note("order"), note("key"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < PORTS.length; i++)
            builder.addSlot(CRAFTING_STATION, 5 + 20 * i, 100).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(note(PORTS[i])));
    }

    LoaderPlate(MachineRecipe recipe) {
        super(recipe, new Modes(MachineRecipe.text("pan.basic"), MachineRecipe.text("pan.quick")),
                new Track(SLIDE, 114, RANGE));
        cache[2] = FIRST;
        cache[6] = QUICK;
        preview().singlePass();
    }

    private int setting() { return preview().setting(0, 2); }
    private boolean lock() { return preview().setting(1, 0) == 1; }
    private LoaderTrial run(boolean fast) {
        int key = setting() + (fast ? 4 : 0) + (lock() ? 8 : 0);
        if (cache[key] == null) cache[key] = new LoaderTrial(setting(), fast, lock());
        return cache[key];
    }

    private LoaderTrial run() { return run(upgraded()); }

    private void seek(int tick, boolean play) {
        long now = now();
        var trial = run();
        preview().cycleTicks(trial.ticks(), now);
        preview().seek((double) tick / trial.ticks(), now);
        if (play) preview().togglePause(now);
    }

    @Override void selectUpgrade(boolean fast) {
        if (fast == upgraded()) return;
        super.selectUpgrade(fast);
        seek(0, true);
    }

    @Override int keyAt(double x, double y) {
        if (y >= 78 && y < 94)
            for (int i = 0; i <= AGAIN; i++) if (x >= X[i] && x < X[i + 1] - 1) return i;
        return -1;
    }

    @Override void pressKey(int key) {
        if (key == LOCK) {
            preview().settingAt(1, lock() ? 0 : 1);
            // Show the last stroke before the receiver signal, not the
            // beginning of a potentially minute-long single-piece run.
            seek(lock() ? run().heldAt() - 10 : run().unloadAt(0) - 10, true);
        } else if (key == LAST) {
            seek(Math.max(0, run().lastLaunch() - CableFeed.QUIET_TICKS), true);
        } else if (key == AGAIN) {
            seek(0, true);
        } else if (key >= 0 && key < LOCK) {
            preview().settingAt(0, key);
            seek(0, true);
        }
    }

    private Component status(Point point) {
        if (point.blocked()) return note("held");
        if (point.ended()) return note("done");
        if (point.basket() > 0) return note("run");
        if (point.dock() > 0) return note("drain");
        if (point.quietLeft(run().limit()) > 0) return note("rest");
        if (point.table() >= run().limit()) return note("ready");
        return note("fill");
    }

    @Override Component stage(double phase) { return status(run().at(phase)); }

    private static String seconds(int ticks) {
        return EngineeringUnits.duration(ticks / (double) Electrical.TICKS_PER_SECOND);
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var point = run().at(phase);
        tip.add(note("ledger", point.source(), point.table(), point.basket(), point.dock(), point.delivered()));
        tip.add(note("work", point.trips(), EngineeringUnits.energy(point.joules()), seconds(point.tick())));
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings ignored) {
        var run = run(fast);
        tip.add(note("speed", seconds(run.beat())));
        tip.add(note("work", run.trips(), EngineeringUnits.energy(run.joules()), seconds(run.ticks())));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        switch (key) {
            case LOCK -> tip.add(note("test"));
            case LAST -> tip.add(note("tail"));
            case AGAIN -> tip.add(note("replay"));
            default -> {
                if (key >= 0 && key < LOCK) tip.add(note("batch", CableFeed.batch(key)));
                else if (x <= 55) tip.add(note("intake"));
                else if (x >= 146 && y < 77) tip.add(note("output"));
                else tip.add(note("meter"));
            }
        }
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int width, int height) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, width, height, 128, 64);
    }

    private static int height(double distance) {
        return 40 + Math.round((float) ((RopeSpan.EYE
                - SPAN.height(distance)) * 10));
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff12232b);
        g.fill(0, 32, 204, 76, INK);
        g.fill(0, 74, 204, 76, EDGE);
        // An eight-block taut span is shown at the same grade in both modes.
        int last = height(0);
        for (int i = 1; i <= 20; i++) {
            int y = height(SPAN.run() * i / 20.0);
            g.fill(57 + 4 * i, Math.min(last, y), 61 + 4 * i, Math.max(last, y) + 1, SILVER);
            g.fill(57 + 4 * i, Math.min(last, y) - 4, 61 + 4 * i, Math.max(last, y) - 3, EDGE);
            last = y;
        }
        for (int x : new int[]{61, 141}) {
            part(g, x - 6, 46, 40, 0, 12, 12);
            part(g, x - 6, 58, 40, 0, 12, 12);
            part(g, x - 10, 68, 0, 17, 20, 6);
            part(g, x - 9, 33, x == 61 ? 0 : 20, 0, 18, 15);
        }
        for (int i = 0; i < 3; i++) {
            int x = 3 + i * 20;
            g.fill(x, 98, x + 20, 118, EDGE);
            g.fill(x + 1, 99, x + 19, 117, INK);
        }
    }

    private void controls(GuiGraphicsExtractor g, LoaderTrial run, float phase) {
        for (int i = 0; i <= AGAIN; i++) {
            int left = X[i], right = X[i + 1] - 1;
            boolean active = i == setting() || i == LOCK && lock();
            int color = i == LOCK ? RED : i >= LOCK ? MINT : GOLD;
            g.fill(left, 78, right, 94, overKey(i) || active ? color : EDGE);
            g.fill(left + 1, 79, right - 1, active ? 92 : 93, overKey(i) ? PLATE : PANEL);
            text(g, i < LOCK ? NUM[CableFeed.batch(i)] : BUTTON[i - LOCK],
                    (left + right) / 2, 82, right - left - 3, active ? color : PAPER);
        }
        g.fill(SLIDE, 113, SLIDE + RANGE, 116, EDGE);
        int cursor = SLIDE + Math.round(RANGE * phase);
        g.fill(SLIDE, 114, cursor + 1, 115, MINT);
        for (int i = 0; i < run.trips(); i++) {
            int a = SLIDE + Math.round((float) RANGE * run.launchAt(i) / run.ticks());
            int b = SLIDE + Math.round((float) RANGE * run.unloadAt(i) / run.ticks());
            g.fill(a, 112, a + 1, 114, GOLD);
            g.fill(b, 115, b + 1, 117, MINT);
        }
        if (run.heldAt() >= 0) {
            int x = SLIDE + Math.round((float) RANGE * run.heldAt() / run.ticks());
            g.fill(x, 111, x + Math.max(1, RANGE * HOLD / run.ticks()), 113, RED);
        }
        g.fill(cursor, 111, cursor + 1, 118, PAPER);
        part(g, cursor - 3, 108, 36, 17, 7, 5);
    }

    private static void tray(GuiGraphicsExtractor g, int x, int count, int limit, int color) {
        g.fill(x - 10, 55, x + 10, 73, EDGE);
        g.fill(x - 9, 56, x + 9, 71, PANEL);
        g.fill(x - 8, 68, x + 8, 70, INK);
        g.fill(x - 8, 68, x - 8 + 16 * count / limit, 70, color);
        text(g, NUM[count], x, 58, 16, count > 0 ? PAPER : SILVER);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var run = run();
        var p = run.at(frame.phase());
        controls(g, run, frame.phase());
        if (lastTick != p.tick()) {
            lastTick = p.tick();
            clock = Component.literal(seconds(lastTick));
        }
        if (lastJ != p.joules()) {
            lastJ = p.joules();
            energy = Component.literal(EngineeringUnits.energy(lastJ));
        }
        text(g, NUM[p.source()], 17, 21, 24, GOLD);
        text(g, status(p), 101, 21, 110, p.blocked() ? RED : PAPER);
        text(g, NUM[p.delivered()], 187, 21, 24, MINT);
        text(g, energy, 91, 99, 47, GOLD);
        text(g, clock, 141, 99, 47, SILVER);
        text(g, NUM[p.trips()], 185, 99, 22, PAPER);
        part(g, 166, 98, 54, 0, 12, 13);

        Transmission.belt(g, 3, 65, 31, p.tick(), upgraded());
        Transmission.belt(g, 169, 65, 31, p.tick(), upgraded());
        double sub = Math.clamp(frame.phase() * run.ticks() - p.tick(), 0, 1);
        double step = ((p.tick() % run.beat()) + sub) / run.beat();
        if (p.source() > 0 && p.table() < run.limit())
            part(g, 4 + (int) (23 * step), 60, 82, 0, 7, 4);
        double out = (p.tick() - p.handedOff() + sub) / run.beat();
        if (p.handedOff() >= 0 && out < 1 && !p.ended())
            part(g, 169 + (int) (23 * out), 60, 82, 0, 7, 4);

        tray(g, 43, p.table(), run.limit(), GOLD);
        tray(g, 159, p.dock(), run.limit(), p.blocked() ? RED : MINT);
        int wait = p.quietLeft(run.limit());
        if (wait > 0) {
            g.fill(34, 52, 52, 54, EDGE);
            g.fill(34, 52, 34 + 18 * (CableFeed.QUIET_TICKS - wait) / CableFeed.QUIET_TICKS, 54, GOLD);
        }
        if (p.blocked()) {
            g.fill(144, 51, 164, 54, RED);
            g.fill(144, 51, 148, 53, PAPER);
        }
        int progress = (int) Math.round(80 * p.position(sub) / SPAN.run());
        int y = height(progress * SPAN.run() / 80.0);
        int x = 61 + progress;
        part(g, 135 - progress, y - 6, 68, 0, 12, 13);
        part(g, x - 6, y, 54, 0, 12, 13);
        if (p.basket() > 0) {
            part(g, x - 3, y + 6, 82, 0, 7, 4);
            text(g, NUM[p.basket()], x, y + 14, 16, GOLD);
        }
    }
}
