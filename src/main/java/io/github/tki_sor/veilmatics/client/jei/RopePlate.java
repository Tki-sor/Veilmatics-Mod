package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.client.RopeSurveyor;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.RopeRun;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;

/// The two orders are identical across trials. Only their release changes.
/// The far bullwheel is a two-axis handle, not an on/off slope preset.
final class RopePlate extends ProcessPlate {
    private static final Identifier PARTS = texture("ropeway_parts");
    private static final int WEST = 21, AXLE = 42, FOOT = 76;
    private static final int RADIX = RopeSpan.MAX_MAST + 1;
    private static final int LEGACY = RADIX * RADIX;
    private static final double STEP = 3.625;
    private static final int[] LOTS = {1, 4, 8, 16, 32, 64};
    private static final Component[] COUNTS = IntStream.of(LOTS)
            .mapToObj(i -> Component.literal((i <= 16 ? "×" : "▣") + i)).toArray(Component[]::new);
    private static final String[] FIT = {"post", "bins", "charge", "box"};
    private static final RopeSpan START = new RopeSpan(14, 6);
    private static final RopeRun FIRST = new RopeRun(START, 16, 16, false);
    private static final RopeRun LAST = new RopeRun(START, 16, 16, true);
    private RopeRun trial = FIRST;
    private Component total = meter(FIRST.joules());
    private Component elapsed = clock(FIRST.arrivalTicks());
    private Component comparison = saving(FIRST);
    private Component length = runLabel(START.run()), slope = riseLabel(START.rise());
    private boolean wheel;

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "ropeway", "rig.title", List.of(),
                List.of(stack(Port.LEFT, ROPEWAY_STATION_ITEM.get(), 2),
                        new Stack(Port.BOTTOM, List.of(WORKS_CRATE_ITEM.get(), Items.BARREL, PALLET_RACK_ITEM.get(), TRANSFER_TRAY_ITEM.get()), 4),
                        new Stack(Port.TOP, List.of(POWER_CABLE_ITEM.get(), ROPE_MAST_ITEM.get()), 1),
                        new Stack(Port.REAR, List.of(SITE_CASE.get(), PARCEL.get()), 1)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN, FIRST.joules(),
                        FIRST.arrivalTicks(), LAST.arrivalTicks()), text("rig.lesson"), text("rig.replay"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < FIT.length; i++) {
            builder.addSlot(CRAFTING_STATION, 4 + i * 20, 97).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("rig.fit." + FIT[i])));
        }
    }

    RopePlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("rig.pair"), text("rig.split")), new Track(87, 113, 110));
    }

    private static Component meter(int amount) { return Component.literal(EngineeringUnits.energy(amount)); }
    private static Component clock(int ticks) { return Component.literal(EngineeringUnits.duration(Electrical.seconds(ticks))); }
    private static Component saving(RopeRun haul) {
        return text(haul.separate() ? "rig.extra" : "rig.saved", EngineeringUnits.energy(haul.savedJ()));
    }
    private static Component runLabel(int run) { return text("rig.run", run); }
    private static Component riseLabel(int rise) { return text("rig.rise", (rise > 0 ? "+" : "") + rise); }
    private int run() { return preview().setting(0, START.run()); }
    private int rise() { return preview().setting(1, 24 + START.rise()) - 24; }
    private int lot(int which) { return preview().setting(2 + which, 3); }
    private int mastCode() { return preview().setting(4, 0); }
    private int near() { return mastCode() % RADIX; }
    private int far() { return mastCode() / RADIX % RADIX; }
    private int east() { return 54 + (int) Math.round(STEP * run()); }
    private int top() { return AXLE - Math.round(rise() * .5F); }
    private int amount(int which) { return LOTS[lot(which)]; }
    private boolean nearPost(double x, double y) { return x >= east() - 14 && x < east() + 19 && Math.abs(y - top()) <= 12; }

    private RopeRun order() {
        var line = trial.line();
        if (line.rise() != rise() || line.run() != run() || line.near() != near()
                || line.far() != far() || line.legacy() != (mastCode() == LEGACY) || trial.forward() != amount(0)
                || trial.back() != amount(1) || trial.separate() != upgraded()) {
            trial = new RopeRun(new RopeSpan(run(), rise(), near(), far(), mastCode() == LEGACY),
                    amount(0), amount(1), upgraded());
            total = meter(trial.joules());
            elapsed = clock(trial.arrivalTicks());
            comparison = saving(trial);
            length = runLabel(run());
            slope = riseLabel(rise());
        }
        return trial;
    }

    private void retime() { preview().cycleTicks(order().arrivalTicks(), now()); }

    @Override void selectUpgrade(boolean alone) {
        super.selectUpgrade(alone);
        retime();
    }

    @Override int keyAt(double x, double y) {
        if (y >= 34 && y < 73) {
            if (x >= 1 && x < 11) return 4;
            if (x >= 192 && x < 203) return 5;
        }
        if (y >= 77 && y < 92) {
            if (x >= 2 && x < 46) return 0;
            if (x >= 158 && x < 202) return 1;
            if (x >= 47 && x < 102) return 2;
            if (x >= 102 && x < 157 && RopeSurveyor.measured() != null) return 3;
        }
        return -1;
    }

    @Override void pressKey(int key) {
        if (key == 0 || key == 1) preview().settingAt(key + 2, (lot(key) + 1) % LOTS.length);
        if (key >= 2 && key <= 5) {
            var span = key >= 4 ? order().nextMast(key == 5) : key == 2 ? START : RopeSurveyor.measured();
            if (span == null) return;
            preview().settingAt(0, span.run());
            preview().settingAt(1, 24 + span.rise());
            preview().settingAt(4, span.legacy() ? LEGACY : span.near() + RADIX * span.far());
        }
        retime();
    }

    @Override boolean regulator(double x, double y) {
        return y < 77 && y > 19 && (nearPost(x, y) || x >= 61 && x <= 181 && y >= 31 && y <= 64);
    }

    // Relative moves start from the current setting. Use a 2px
    // screen throw per metre, so every integer grade can be reached.
    private double grabX, grabY;
    private int work = -1;
    private Component spool = Component.empty();
    @Override void beginAdjust(double x, double y) {
        wheel = nearPost(x, y);
        grabX = wheel ? x - run() * STEP : 54;
        grabY = wheel ? y + rise() * 2 : AXLE;
        adjust(x, y);
    }
    @Override void adjust(double x, double y) {
        int reach = Math.clamp((int) Math.round((x - grabX) / STEP), 2, RopeSpan.MAX_RUN);
        int limit = Math.min(RopeSpan.MAX_RISE, reach - 2);
        int grade = Math.clamp((int) Math.round((grabY - y) / (wheel ? 2.0 : .5)), -limit, limit);
        if (reach == run() && grade == rise()) return;
        if (mastCode() == LEGACY) preview().settingAt(4, 0);
        preview().settingAt(0, reach);
        preview().settingAt(1, 24 + grade);
        retime();
    }

    @Override Component stage(double phase) {
        var frame = order().sample(phase);
        if (frame.docked()) return text(phase >= 1 ? "rig.delivered" : "rig.exchange");
        return text(upgraded() ? frame.returning() ? "rig.back" : "rig.out" : "rig.together");
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var schedule = order();
        var flight = schedule.sample(frame.phase());
        int east = east(), top = top();
        tower(g, WEST, AXLE);
        tower(g, east, top);
        int step = east - WEST;
        // Collapse each level run to a single strip. At most two slopes
        // per wire, including a low point between the end posts.
        int x = WEST, old = AXLE;
        for (int i = 1; i <= step + 1; i++) {
            int y = wire(schedule.line(), Math.min(i, step) * (double) run() / step);
            if (y == old && i <= step) continue;
            int last = WEST + i;
            g.fill(x, old - 5, last, old - 3, INK);
            g.fill(x, old - 4, last, old - 3, 0xFF67A697);
            g.fill(x, old + 2, last, old + 4, INK);
            g.fill(x, old + 3, last, old + 4, 0xFFC78A55);
            x = last;
            old = y;
        }
        int f = (int) Math.round(flight.outward() / run() * step);
        int mate = step - f;
        basket(g, WEST + mate - 1, wire(schedule.line(), run() - flight.outward()) - 4, false, flight.rearDrop(),
                flight.secondLoaded() && !flight.returning() ? 1 : -1);
        basket(g, WEST + f + 1, wire(schedule.line(), flight.outward()) + 3, true, flight.frontDrop(),
                flight.firstLoaded() ? 0 : flight.secondLoaded() && flight.returning() ? 1 : -1);
        // The doors mask the cars exactly at their dwell points.
        part(g, WEST - 9, AXLE - 7, 0, 0, 18, 15);
        part(g, east - 9, top - 7, 20, 0, 18, 15);
        part(g, east + 9, top - 5, 23, 17, 9, 9);
        ratchet(g, 2, near(), overKey(4), GOLD);
        ratchet(g, 193, far(), overKey(5), MINT);
        if (adjusting()) {
            g.fill(east - 9, top - 9, east + 9, top - 8, MINT);
            g.fill(east - 9, top + 9, east + 9, top + 10, MINT);
        }
        // Payment changes at the beginning of a stroke, not continuously.
        if (work != flight.spentJ()) {
            work = flight.spentJ();
            spool = meter(work);
        }
        g.fill(3, 20, 57, 31, 0xDA112029);
        g.fill(64, 20, 138, 31, 0xDA112029);
        ProcessArt.text(g, spool, 30, 21, 51, SILVER);
        ProcessArt.text(g, comparison, 101, 21, 70, upgraded() ? GOLD : MINT);
        for (int which = 0; which < 2; which++) {
            boolean isBack = which == 1;
            int x0 = isBack ? 160 : 4;
            part(g, x0 + 2, 80, isBack ? 66 : 56, 17, 8, 8);
            ProcessArt.text(g, COUNTS[lot(which)], x0 + 25, 80, 26, overKey(which) ? PAPER : isBack ? MINT : GOLD);
            if (overKey(which)) g.fill(x0 + 1, 89, x0 + 39, 90, PAPER);
        }
        ProcessArt.text(g, length, 74, 80, 48, overKey(2) ? GOLD : PAPER);
        ProcessArt.text(g, slope, 129, 80, 48, overKey(3) ? GOLD : RopeSurveyor.measured() != null ? MINT : PAPER);
        ProcessArt.text(g, total, 113, 97, 52, GOLD);
        ProcessArt.text(g, elapsed, 171, 97, 52, MINT);
        int cursor = 87 + Math.round(110 * frame.phase());
        g.fill(87, 113, cursor + 1, 114, GOLD);
        if (upgraded()) g.fill(142, 110, 143, 117, SILVER);
        g.fill(cursor, 111, cursor + 1, 117, PAPER);
        part(g, cursor - 3, 108, 36, 17, 7, 5);
    }

    private int wire(RopeSpan span, double distance) {
        // Preserve the real sag profile, exaggerating its central dip
        // only. The vertical hardware offsets keep the two ropes legible.
        double bent = span.height(distance) - RopeSpan.EYE - span.near();
        double u = Math.clamp((distance - RopeSpan.LEAD) / (run() - 2 * RopeSpan.LEAD), 0, 1);
        double sag = 4 * span.sag() * u * (1 - u);
        return AXLE - Math.round((float) ((bent + sag) * .5 - sag * 8));
    }

    private static void ratchet(GuiGraphicsExtractor g, int x, int count, boolean active, int ink) {
        g.fill(x, 35, x + 9, 72, INK);
        for (int i = 0; i < RopeSpan.MAX_MAST; i++) {
            int y = 54 - i * 6;
            g.fill(x + 2, y, x + 7, y + 4, count > i ? ink : 0xFF39474C);
            g.fill(x + 2, y, x + 7, y + 1, count > i ? PAPER : 0xFF536771);
        }
        ProcessArt.text(g, MASTS[count], x + 4, 61, 8, active ? PAPER : ink);
        if (active) g.fill(x, 35, x + 9, 36, PAPER);
    }

    private static final Component[] MASTS = IntStream.rangeClosed(0, RopeSpan.MAX_MAST)
            .mapToObj(i -> Component.literal(Integer.toString(i))).toArray(Component[]::new);

    private void basket(GuiGraphicsExtractor g, int x, int y, boolean foreground, double drop, int load) {
        int hoist = (int) Math.round(drop * 2);
        if (hoist > 0) {
            g.fill(x - 1, y - 1, x + 1, y + hoist, INK);
            g.fill(x, y, x + 1, y + hoist, SILVER);
            y += hoist;
        }
        part(g, x - 6, y - 1, foreground ? 54 : 68, 0, 12, 13);
        if (load < 0) return;
        int u = amount(load) > 16 ? 98 : load == 0 ? 82 : 90;
        part(g, x - 3, y + 5, u, 0, 7, 4);
    }

    private static void tower(GuiGraphicsExtractor g, int centre, int top) {
        for (int y = top + 5; y < FOOT - 2; y += 12)
            part(g, centre - 6, y, 40, 0, 12, Math.min(12, FOOT - 2 - y));
        part(g, centre - 10, FOOT - 5, 0, 17, 20, 6);
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 128, 64);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean separate, Ratings ignored) {
        var offer = new RopeRun(order().line(), amount(0), amount(1), separate);
        tip.add(text(separate ? "rig.split_hint" : "rig.pair_hint"));
        bill(tip, offer);
    }
    private static void bill(ITooltipBuilder tip, RopeRun offer) {
        tip.add(text("rig.bill", offer.forward(), offer.back(), EngineeringUnits.energy(offer.joules()),
                EngineeringUnits.duration(Electrical.seconds(offer.arrivalTicks()))));
        tip.add(saving(offer));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (key == 0 || key == 1) {
            tip.add(text(key == 0 ? "rig.outbound" : "rig.inbound", amount(key), LOTS[(lot(key) + 1) % LOTS.length]));
            tip.add(text("rig.fit.box"));
        } else if (key == 4 || key == 5) {
            var next = order().nextMast(key == 5);
            var span = order().line();
            tip.add(text(key == 4 ? "rig.mast_near" : "rig.mast_far", key == 4 ? near() : far(),
                    key == 4 ? next.near() : next.far()));
            tip.add(text("rig.mast_grade", span.baseRise(), span.rise()));
            if (next == span) tip.add(text("rig.mast_max"));
            else bill(tip, new RopeRun(next, amount(0), amount(1), upgraded()));
        } else if (key == 2) {
            tip.add(text("rig.reset"));
            tip.add(text("rig.fit.post"));
        } else if (x >= 102 && x < 157 && y >= 77 && y < 92) {
            var measured = RopeSurveyor.measured();
            if (measured != null) {
                tip.add(text("rig.recall", measured.run(), measured.rise()));
                tip.add(text("rig.mast_pair", measured.near(), measured.far()));
            }
            tip.add(text("rig.probe"));
        } else if (x < 82 && y > 92) return;
        else if (regulator(x, y)) {
            tip.add(text("rig.drag", run(), rise()));
            tip.add(text("rig.fit.post"));
            bill(tip, order());
        } else if (x < 40 && y >= 31) {
            tip.add(text("rig.fit.bins"));
            tip.add(text("rig.fit.charge"));
        } else {
            bill(tip, order());
            tip.add(text("rig.tariff"));
            tip.add(text("rig.payment"));
        }
    }
}
