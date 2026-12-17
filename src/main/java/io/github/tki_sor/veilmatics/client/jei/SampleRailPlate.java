package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.research.ResearchView.SAMPLE_J;
import static io.github.tki_sor.veilmatics.server.SampleCarouselEntity.*;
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

/// One shared feed. Add travel or open an upstairs branch: the time to
/// the first result changes, but a received specimen still needs 4 kJ.
final class SampleRailPlate extends ProcessPlate {
    private static final int N = 4, INITIAL = 3, LIMIT = 8;
    private static final int SCAN = SAMPLE_J * Electrical.TICKS_PER_SECOND / AnalyzerEntity.RATED_W;
    private static final int LOW = 98, HIGH = 65, INLET = 42, OUTLET = 162;
    private static final int STEEL = 0xff567682, FRAME = 0xff304e58, COPPER = 0xffae6840, BED = 0xff142a34;
    private static final String[] TAGS = {"disk", "track", "analyzer", "specimen"};
    private static final Component TOTAL = Component.literal(EngineeringUnits.energy(N * SAMPLE_J));
    private final ItemStack specimen, station;
    private final Session[] choices = new Session[2 * LIMIT];

    private record Shipment(int side, int angle, int turn, int start, int depart, int arrival, int scan) {}
    private record Session(int span, boolean two, Shipment[] pieces, int ticks,
                           Component length, Component duration, Component load, Component transit) {
        static Session run(int span, boolean two) {
            int[] available = new int[2];
            int ticks = 0, angle = 0, ready = 0;
            Shipment[] pieces = new Shipment[N];
            for (int i = 0; i < N; i++) {
                int side = two ? i % 2 : 0;
                int turn = turns(i + angle, 1);
                int leave = ready + travelTicks(turn);
                int arrive = leave + (span + side) * Carriage.TICKS;
                int scan = Math.max(available[side], arrive);
                pieces[i] = new Shipment(side, angle, turn, ready, leave, arrive, scan);
                available[side] = scan + SCAN;
                ticks = Math.max(ticks, available[side]);
                angle = (angle + turn) & 3;
                ready = leave;
            }
            return new Session(span, two, pieces, ticks, say("distance", span),
                    Component.literal(EngineeringUnits.duration(Electrical.seconds(ticks))),
                    Component.literal(EngineeringUnits.power((two ? 2 : 1) * AnalyzerEntity.RATED_W)),
                    Component.literal(EngineeringUnits.duration(Electrical.seconds(span * Carriage.TICKS))));
        }
    }

    private static Component say(String key, Object... args) {
        return MachineRecipe.text("sample_rail." + key, args);
    }

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "sample_rail", "sample_rail.title",
                List.of(stack(Port.TOP, LOAD_SPECIMEN.get(), N)),
                List.of(stack(Port.FRONT, SAMPLE_CAROUSEL_ITEM.get(), 1), stack(Port.RIGHT, SAMPLE_TRACK_ITEM.get(), 1),
                        stack(Port.LEFT, INDUSTRIAL_ANALYZER_ITEM.get(), 1)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN, N * SAMPLE_J, Session.run(INITIAL, true).ticks, 0),
                say("disk"), say("track"), say("analyzer"));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe r, long bucket) {
        for (int i = 0; i < TAGS.length; i++)
            b.addSlot(i == 3 ? INPUT : CRAFTING_STATION, 5 + 24 * i, 23)
                    .addItemStacks((i == 3 ? r.inputs().getFirst() : r.kept().get(i)).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(say(TAGS[i])));
    }

    SampleRailPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(7, 46, 190));
        specimen = recipe.inputs().getFirst().displayStacks().getFirst().copyWithCount(1);
        station = INDUSTRIAL_ANALYZER_ITEM.get().getDefaultInstance();
    }

    private Session run() {
        int span = Math.clamp(preview().setting(0, INITIAL), 1, LIMIT);
        boolean two = preview().setting(1, 1) != 0;
        int i = span - 1 + (two ? LIMIT : 0);
        if (choices[i] == null) choices[i] = Session.run(span, two);
        return choices[i];
    }

    @Override int keyAt(double x, double y) {
        if (Math.abs(y - HIGH) > 13) return -1;
        if (x >= OUTLET && x < 201) return 2;
        if (x >= 5 && x < 24) return 0;
        return x >= 65 && x < 84 ? 1 : -1;
    }

    @Override void pressKey(int key) {
        var r = run();
        if (key == 2) preview().settingAt(1, r.two ? 0 : 1);
        else preview().settingAt(0, Math.clamp(r.span + (key == 0 ? -1 : 1), 1, LIMIT));
        if (run() == r) return;
        long clock = now();
        preview().cycleTicks(run().ticks, clock);
        preview().seek(0, clock);
        preview().togglePause(clock);
    }

    @Override Component stage(double phase) {
        var r = run();
        int done = 0;
        for (var piece : r.pieces) if (phase * r.ticks >= piece.scan + SCAN) done++;
        return MachineRecipe.text("sample_bank.step", done, N);
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var r = run();
        if (keyAt(x, y) == 2) tip.add(say(r.two ? "remove" : "add"));
        else if (y >= 51 && y < 82 && x < 90) tip.add(say("length", r.length, r.transit));
        else if (x < INLET && y >= 81) tip.add(say("disk"));
        else tip.add(say("track"));
        tip.add(say("batch", r.load, TOTAL, r.duration));
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff12232b);
        for (int i = 0; i < TAGS.length; i++) {
            int x = 13 + i * 24;
            g.fill(x - 10, 21, x + 10, 41, i == 3 ? COPPER : STEEL);
            g.fill(x - 9, 22, x + 9, 40, INK);
        }
        g.fill(7, 45, 198, 48, FRAME);
    }

    private void button(GuiGraphicsExtractor g, int x, int key, boolean enabled) {
        int color = enabled ? overKey(key) ? GOLD : SILVER : FRAME;
        g.fill(x - 8, HIGH - 8, x + 9, HIGH + 9, color);
        g.fill(x - 7, HIGH - 7, x + 8, HIGH + 8, INK);
        g.fill(x - 4, HIGH - 1, x + 5, HIGH + 1, color);
        if (key == 1) g.fill(x - 1, HIGH - 4, x + 1, HIGH + 4, color);
    }

    private void station(GuiGraphicsExtractor g, Session r, int side, float tick) {
        boolean active = side == 0 || r.two;
        int y = side == 0 ? LOW : HIGH;
        int queue = 0;
        float work = -1;
        for (var parcel : r.pieces) if (parcel.side == side && tick >= parcel.arrival) {
            if (tick < parcel.scan) queue++;
            else if (tick < parcel.scan + SCAN) work = (tick - parcel.scan) / SCAN;
        }
        int rim = side == 1 && overKey(2) ? GOLD : work >= 0 ? MINT : active ? STEEL : FRAME;
        g.fill(OUTLET, y - 13, 201, y + 14, rim);
        g.fill(OUTLET + 1, y - 12, 200, y + 13, INK);
        if (!active) {
            g.fill(177, y - 1, 186, y + 1, rim);
            g.fill(181, y - 4, 183, y + 5, rim);
            return;
        }
        g.item(station, 167, y - 10);
        if (work >= 0) icon(g, 190, y - 2, 11);
        g.fill(165, y + 8, 198, y + 11, FRAME);
        if (work >= 0) g.fill(165, y + 8, 166 + Math.round(32 * work), y + 11, MINT);
        for (int i = 0; i < queue; i++) g.fill(184 + i * 4, y + 5, 187 + i * 4, y + 7, GOLD);
    }

    private void icon(GuiGraphicsExtractor g, float x, float y, int width) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x - width / 2F, y - width / 2F);
        pose.scale(width / 16F);
        g.item(specimen, 0, 0);
        pose.popMatrix();
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        Session r = run();
        float t = frame.phase() * r.ticks;
        text(g, r.load, 112, 27, 29, MINT);
        text(g, TOTAL, 148, 27, 34, SILVER);
        text(g, r.duration, 184, 27, 34, GOLD);
        int cursor = 7 + Math.round(frame.phase() * 190);
        g.fill(7, 45, cursor, 48, MINT);
        g.fill(cursor - 1, 43, cursor + 2, 50, GOLD);
        button(g, 14, 0, r.span > 1);
        button(g, 74, 1, r.span < LIMIT);
        text(g, r.length, 44, HIGH - 4, 38, PAPER);
        float span = (OUTLET - INLET) / (float) r.span;
        int riser = OUTLET - Math.round(span / 2);
        g.fill(INLET, LOW - 5, OUTLET, LOW + 6, STEEL);
        g.fill(INLET, LOW - 3, OUTLET, LOW + 4, INK);
        for (int i = 0; i < r.span; i++) {
            int x = INLET + Math.round((i + .5f) * span);
            g.fill(x - 2, LOW - 6, x + 2, LOW + 7, COPPER);
        }
        if (r.two) {
            g.fill(riser - 5, HIGH - 5, riser + 6, LOW + 5, STEEL);
            g.fill(riser, HIGH - 5, OUTLET, HIGH + 6, STEEL);
            g.fill(riser - 3, HIGH - 3, riser + 4, LOW + 3, INK);
            g.fill(riser, HIGH - 3, OUTLET, HIGH + 4, INK);
            g.fill(riser - 2, HIGH - 6, riser + 2, HIGH + 7, COPPER);
        }
        station(g, r, 0, t);
        station(g, r, 1, t);

        int next = 0;
        while (next < N && t >= r.pieces[next].depart) next++;
        var stroke = r.pieces[Math.min(next, N - 1)];
        double angle = stroke.angle + rotation(stroke.turn, t - stroke.start);
        g.fill(4, LOW - 18, INLET, LOW + 19, COPPER);
        g.fill(5, LOW - 17, INLET - 1, LOW + 18, BED);
        g.fill(21, LOW - 2, 26, LOW + 3, next == N ? STEEL : MINT);
        for (int i = 0; i < N; i++) {
            var part = r.pieces[i];
            if (t >= part.arrival) continue;
            float x, y;
            if (t < part.depart) {
                double a = (angle + i) * Math.PI / 2;
                float radius = 11 + (i == next ? Math.clamp((t - stroke.depart + 3) / 3, 0, 1) * 8 : 0);
                x = 23 + radius * (float) Math.sin(a);
                y = LOW - radius * (float) Math.cos(a);
            } else {
                float along = (t - part.depart) / Carriage.TICKS;
                float lift = part.side == 0 ? 0 : Math.clamp(along - (r.span - .5F), 0, 1);
                x = INLET + span * (along - lift);
                y = LOW - lift * (LOW - HIGH);
                g.fill((int) x - 6, (int) y - 6, (int) x + 7, (int) y + 7, GOLD);
                g.fill((int) x - 5, (int) y - 5, (int) x + 6, (int) y + 6, INK);
            }
            icon(g, x, y, 10);
        }
    }
}
