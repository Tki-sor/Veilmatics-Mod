package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.research.ResearchView.SAMPLE_J;
import static io.github.tki_sor.veilmatics.server.SampleCarouselEntity.travelTicks;
import static io.github.tki_sor.veilmatics.server.SampleCarouselEntity.turns;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.server.AnalyzerEntity;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/// A single preloaded tray. Switch out a bench and the same four parts take
/// different routes. A queued part cannot start until its bench has finished
/// the preceding one. This is a rated example, never a live research estimate.
final class SampleBankPlate extends ProcessPlate {
    private static final int N = 4, ALL = (1 << N) - 1, WATTS = AnalyzerEntity.RATED_W;
    private static final int SCAN = SAMPLE_J * Electrical.TICKS_PER_SECOND / WATTS;
    private static final int MX = 150, MY = 70, SPAN = 37;
    private static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};
    private static final int STEEL = 0xFF55747B, DECK = 0xFF1E3B46, RIM = 0xFF344C54, CU = 0xFFB06C45;
    private static final String[] EQUIPMENT = {"hub", "bench", "stack"};
    private static final Component ENERGY = Component.literal(EngineeringUnits.energy(N * SAMPLE_J));
    private static final Component UNIT = Component.literal(EngineeringUnits.energy(SAMPLE_J));
    private static final Component TIME = Component.literal(EngineeringUnits.duration(Electrical.seconds(SCAN)));
    private static final Component DRAW = Component.literal(EngineeringUnits.power(WATTS));
    private static final int PAIR = 0b1010;
    private static final Scrubber TRACK = new Scrubber() {
        @Override public boolean contains(double x, double y) { return x >= 15 && x < 94 && y >= 72 && y < 117; }
        @Override public double fraction(double x, double y) { return Math.clamp((x - 17) / 74, 0, 1); }
    };
    private final ItemStack lab = new ItemStack(INDUSTRIAL_ANALYZER_ITEM.get());
    private final ItemStack specimen;
    private final Run[] cache = new Run[ALL + 1];

    private record Stroke(int from, int quarters, int lane, int leave, int arrive, int start, int end) {}

    private record Run(int mask, Stroke[] parts, int ticks, Component bank, Component duration) {
        static Run place(int mask) {
            int[] free = new int[N];
            int count = Integer.bitCount(mask);
            int angle = 0, cursor = 0, clock = 0, finish = 0;
            Stroke[] parts = new Stroke[N];
            for (int i = 0; i < N; i++) {
                while ((mask & 1 << cursor) == 0) cursor = (cursor + 1) % N;
                int quarters = turns(i + angle, cursor);
                int arrive = clock + travelTicks(quarters);
                int start = Math.max(free[cursor], arrive);
                free[cursor] = start + SCAN;
                parts[i] = new Stroke(angle, quarters, cursor, clock, arrive, start, free[cursor]);
                finish = Math.max(finish, free[cursor]);
                clock = arrive;
                angle = (angle + quarters) & 3;
                cursor = (cursor + 1) % N;
            }
            return new Run(mask, parts, finish, Component.literal(EngineeringUnits.power(count * WATTS)),
                    Component.literal(EngineeringUnits.duration(Electrical.seconds(finish))));
        }
    }

    private static Component say(String key, Object... args) {
        return MachineRecipe.text("sample_bank." + key, args);
    }

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "sample_bank", "sample_bank.title",
                List.of(stack(Port.TOP, IRON_PLATE.get(), N)),
                List.of(stack(Port.FRONT, SAMPLE_CAROUSEL_ITEM.get(), 1), stack(Port.RIGHT, INDUSTRIAL_ANALYZER_ITEM.get(), 1)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN, N * SAMPLE_J, Run.place(PAIR).ticks, 0),
                say("hub"), say("bench"), say("stack"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < EQUIPMENT.length; i++)
            builder.addSlot(i == 2 ? INPUT : CRAFTING_STATION, 6 + i * 34, 25)
                    .addItemStacks((i == 2 ? recipe.inputs().getFirst() : recipe.kept().get(i)).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(say(EQUIPMENT[i])));
    }

    SampleBankPlate(MachineRecipe recipe) {
        super(recipe, null, TRACK);
        specimen = recipe.inputs().getFirst().displayStacks().getFirst().copyWithCount(1);
    }

    private Run run() {
        int mask = preview().setting(0, PAIR) & ALL;
        if (mask == 0) mask = PAIR;
        if (cache[mask] == null) cache[mask] = Run.place(mask);
        return cache[mask];
    }

    @Override int keyAt(double x, double y) {
        for (int i = 0; i < N; i++)
            if (Math.abs(x - (MX + DX[i] * SPAN)) <= 13 && Math.abs(y - (MY + DY[i] * SPAN)) <= 13) return i;
        return -1;
    }

    @Override void pressKey(int key) {
        int mask = run().mask ^ 1 << key;
        if (mask == 0) return;
        preview().settingAt(0, mask);
        long now = now();
        preview().cycleTicks(run().ticks, now);
        preview().seek(0, now);
        preview().togglePause(now);
    }

    @Override Component stage(double phase) {
        int done = 0;
        Run run = run();
        for (var p : run.parts) if (phase * run.ticks >= p.end) done++;
        return say("step", done, N);
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int lane = keyAt(x, y);
        Run run = run();
        if (lane >= 0) {
            tip.add(say((run.mask & 1 << lane) == 0 ? "add" : run.mask == 1 << lane ? "last" : "remove"));
            tip.add(say("single", DRAW, UNIT, TIME));
        } else if (x < 97) {
            tip.add(say("rated", Integer.bitCount(run.mask), run.bank, run.duration));
            tip.add(say("single", DRAW, UNIT, TIME));
        } else {
            tip.add(say("hub"));
            tip.add(say("stack"));
        }
    }

    private static void icon(GuiGraphicsExtractor g, ItemStack stack, float x, float y, int size) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x - size / 2f, y - size / 2f);
        pose.scale(size / 16f);
        g.item(stack, 0, 0);
        pose.popMatrix();
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xFF12232B);
        g.fill(96, 19, 97, 122, RIM);
        for (int i = 0; i < N; i++) {
            int x = MX + DX[i] * 20, y = MY + DY[i] * 20;
            g.fill(x - 7, y - 7, x + 8, y + 8, STEEL);
            g.fill(x - 6, y - 6, x + 7, y + 7, INK);
        }
        for (int i = 0; i < 3; i++) {
            int x = 14 + i * 34;
            g.fill(x - 10, 23, x + 10, 43, i == 2 ? CU : STEEL);
            g.fill(x - 9, 24, x + 9, 42, INK);
        }
        g.fill(27, 32, 35, 34, SILVER);
        g.fill(30, 29, 32, 37, SILVER);
        for (int i = 0; i < 4; i++) g.fill(62 + i, 32 - i, 63 + i, 34 + i, GOLD);
    }

    private static int mark(float tick, int end) { return 17 + Math.round(tick * 74 / end); }

    private void timeline(GuiGraphicsExtractor g, Run run, float tick) {
        text(g, run.bank, 23, 48, 42, MINT);
        text(g, ENERGY, 71, 48, 44, SILVER);
        text(g, say("batch", run.duration), 48, 60, 89, PAPER);
        for (int i = 0; i < N; i++) {
            int y = 74 + 11 * i;
            int ink = (run.mask & 1 << i) != 0 ? overKey(i) ? GOLD : SILVER : STEEL;
            g.fill(5, y, 13, y + 8, RIM);
            g.fill(6, y + 1, 12, y + 7, INK);
            int x = 9 + 2 * DX[i], v = y + 4 + 2 * DY[i];
            g.fill(x - 1, v - 1, x + 1, v + 1, ink);
            g.fill(17, y + 1, 92, y + 7, INK);
        }
        for (var p : run.parts) {
            int y = 75 + 11 * p.lane;
            int left = mark(p.start, run.ticks), right = mark(p.end, run.ticks);
            int current = Math.clamp(mark(tick, run.ticks), left, right);
            g.fill(left, y, right, y + 6, overKey(p.lane) ? CU : STEEL);
            if (current > left) g.fill(left, y, current, y + 6, MINT);
            g.fill(left, y, left + 1, y + 6, INK);
            if (p.arrive < p.start) g.fill(mark(p.arrive, run.ticks), y + 6, left, y + 7, CU);
        }
        int cursor = mark(tick, run.ticks);
        g.fill(cursor, 73, cursor + 1, 116, GOLD);
        g.fill(cursor - 1, 71, cursor + 2, 74, GOLD);
        g.fill(cursor - 1, 116, cursor + 2, 118, GOLD);
    }

    private void bench(GuiGraphicsExtractor g, Run run, int i, float tick) {
        int x = MX + SPAN * DX[i], y = MY + SPAN * DY[i];
        boolean active = (run.mask & 1 << i) != 0;
        int queue = 0, progress = 0;
        boolean done = false;
        for (var p : run.parts) if (p.lane == i) {
            if (tick >= p.end) done = true;
            else if (tick >= p.start) progress = 1 + (int) (19 * (tick - p.start) / SCAN);
            else if (tick >= p.arrive) queue++;
        }
        int rim = overKey(i) ? GOLD : progress > 0 ? MINT : active ? STEEL : RIM;
        g.fill(x - 11, y - 13, x + 12, y + 13, rim);
        g.fill(x - 13, y - 11, x + 14, y + 11, rim);
        g.fill(x - 12, y - 10, x + 13, y + 10, INK);
        g.fill(x - 10, y - 12, x + 11, y + 12, INK);
        if (!active) {
            g.fill(x - 4, y - 1, x + 5, y + 2, rim);
            g.fill(x - 1, y - 4, x + 2, y + 5, rim);
            return;
        }
        g.fill(x - 10, y - 10, x + 11, y + 8, DECK);
        icon(g, lab, x, y - 1, 20);
        g.fill(x - 10, y + 8, x + 11, y + 11, RIM);
        if (progress > 0 || done) g.fill(x - 10, y + 8, x - 10 + (progress > 0 ? progress : 21), y + 11, MINT);
        for (int j = 0; j < queue; j++) g.fill(x - 9 + j * 5, y - 11, x - 6 + j * 5, y - 9, GOLD);
    }

    private void index(GuiGraphicsExtractor g, Run run, float tick) {
        int active = 0;
        while (active < N && tick >= run.parts[active].arrive) active++;
        var stroke = run.parts[Math.min(N - 1, active)];
        float progress = Math.clamp((tick - stroke.leave) / (stroke.arrive - stroke.leave), 0, 1);
        float swivel = Math.min(1, progress * 1.6f);
        double angle = stroke.from + stroke.quarters * swivel * swivel * (3 - 2 * swivel);
        for (int i = 0; i < N; i++) {
            int x = MX + 21 * DX[i], y = MY + 21 * DY[i];
            int color = active < N && i == stroke.lane ? GOLD : RIM;
            g.fill(x - 3, y - 3, x + 4, y + 4, color);
        }
        g.fill(MX - 13, MY - 18, MX + 14, MY + 19, CU);
        g.fill(MX - 18, MY - 13, MX + 19, MY + 14, CU);
        g.fill(MX - 12, MY - 17, MX + 13, MY + 18, DECK);
        g.fill(MX - 17, MY - 12, MX + 18, MY + 13, DECK);
        for (int i = 0; i < N; i++) {
            double a = (angle + i) * Math.PI / 2;
            float dx = (float) Math.sin(a), dy = (float) -Math.cos(a);
            int x = MX + Math.round(11 * dx), y = MY + Math.round(11 * dy);
            g.fill(x - 5, y - 5, x + 6, y + 6, i == active ? GOLD : STEEL);
            g.fill(x - 4, y - 4, x + 5, y + 5, INK);
            if (i < active) continue;
            float reach = i == active ? 11 + 22 * Math.max(0, (progress - .625f) / .375f) : 11;
            icon(g, specimen, MX + reach * dx, MY + reach * dy, 12);
        }
        g.fill(MX - 4, MY - 4, MX + 5, MY + 5, CU);
        g.fill(MX - 3, MY - 3, MX + 4, MY + 4, INK);
        g.fill(MX - 2, MY - 2, MX + 3, MY + 3, active < N ? MINT : STEEL);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var run = run();
        float tick = frame.phase() * run.ticks;
        timeline(g, run, tick);
        for (int i = 0; i < N; i++) bench(g, run, i, tick);
        index(g, run, tick);
    }
}
