package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.RailBill;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;


/// One visit to the depot. Cruise is illustrative; the two counters,
/// time at the platform and energy always come from the real manifest.
final class SidingPlate extends ProcessPlate {
    private static final Identifier PARTS = texture("rail_yard_parts");
    private static final int APPROACH = 29, LEAVE = 31;
    private static final String[] FIT = {"head", "body", "cart", "rail"};
    private static final int[] STOCK = {8, 0, 4, 16, 24, 32, 48, 64};
    private static final int[] CARGO = {16, 32, 64, 1, 8};
    private static final Quote DEFAULT = new Quote(false, 8, 16, 2);

    private record Quote(boolean collect, int stock, int cargo, int stop) {
        int initial() { return collect ? 0 : cargo; }
        int reserve() { return RailBill.reserve(stop); }
        int move() { return RailBill.allowance(collect ? cargo : 0, reserve(), initial(), stock); }
        int lifts() { return Math.ceilDiv(move(), 8); }
        int joules() { return move() == 0 ? 0 : (lifts() + 1) * RailBill.JOULES; }
        int work() { return move() == 0 ? 0 : 1 + lifts() * RailBill.PERIOD; }
        int cycle() { return APPROACH + work() + LEAVE; }
        int depot(int n) { return stock + (collect ? -n : n); }
        int car(int n) { return initial() + (collect ? n : -n); }
        String seconds() { return EngineeringUnits.duration(Electrical.seconds(work())); }
        Component goal() {
            if (reserve() == 0) return text("wayside.all");
            return text(collect ? "wayside.keep" : "wayside.fill", reserve());
        }
    }

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "wayside_loader", "wayside.title", List.of(),
                List.of(stack(Port.LEFT, WAYSIDE_LOADER_ITEM.get(), 1),
                        stack(Port.REAR, SHUTTLE_DOCK_ITEM.get(), 1),
                        stack(Port.TOP, Items.CHEST_MINECART, 1),
                        stack(Port.BOTTOM, Items.DETECTOR_RAIL, 1)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN, DEFAULT.joules(),
                        DEFAULT.cycle(), DEFAULT.cycle()), text("wayside.lesson"), text("wayside.launch"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < FIT.length; i++) {
            builder.addSlot(CRAFTING_STATION, 4 + i * 20, 97).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("wayside.fit." + FIT[i])));
        }
    }

    private Quote order = DEFAULT;
    private Component goal = order.goal(), cost = energy(order), hold = time(order);
    private final Component[] stage = {
            text("wayside.arrive"), text("wayside.loading"), text("wayside.unloading"),
            text("wayside.go"), text("wayside.pass")
    };
    private final Component depot = text("wayside.depot"), wagon = text("wayside.wagon");
    private int settled = -1;
    private Component depotCount = Component.empty(), wagonCount = Component.empty();

    SidingPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("wayside.drop"), text("wayside.pick")), new Track(87, 113, 110));
    }

    private static Component energy(Quote q) { return Component.literal(EngineeringUnits.energy(q.joules())); }
    private static Component time(Quote q) { return q.move() == 0 ? text("wayside.pass") : Component.literal(q.seconds()); }
    private int stock() { return preview().setting(0, 0); }
    private int cargo() { return preview().setting(1, 0); }
    private int stop() { return preview().setting(2, 2); }
    private Quote quote(boolean collect) { return new Quote(collect, STOCK[stock()], CARGO[cargo()], stop()); }
    private Quote order() {
        if (order.collect() != upgraded() || order.stock() != STOCK[stock()] || order.cargo() != CARGO[cargo()]
                || order.stop() != stop()) {
            order = quote(upgraded());
            goal = order.goal();
            cost = energy(order);
            hold = time(order);
            settled = -1;
        }
        return order;
    }
    private void reprice() { preview().cycleTicks(order().cycle(), now()); }
    @Override void selectUpgrade(boolean pickUp) {
        super.selectUpgrade(pickUp);
        reprice();
    }
    @Override int keyAt(double x, double y) {
        if (y < 32 || y >= 92) return -1;
        if (x < 50) return 0;
        return x >= 154 ? 1 : -1;
    }
    @Override void pressKey(int key) {
        if (key == 0) preview().settingAt(0, (stock() + 1) % STOCK.length);
        if (key == 1) preview().settingAt(1, (cargo() + 1) % CARGO.length);
        reprice();
    }
    @Override boolean regulator(double x, double y) {
        return x >= 50 && x < 154 && y >= 60 && y < 92;
    }
    @Override void adjust(double x, double y) {
        int dial = Math.clamp(Math.round((x - 62) / 16), 0, 5);
        if (dial != stop()) {
            preview().settingAt(2, dial);
            reprice();
        }
    }

    private static int settled(Quote q, double at) {
        if (at < 1) return 0;
        int completed = (int) ((at - 1) / RailBill.PERIOD + .66);
        return Math.min(q.move(), completed * 8);
    }
    private Component phase(Quote q, double at) {
        if (q.move() == 0) return stage[4];
        if (at < 0) return stage[0];
        if (at >= q.work()) return stage[3];
        return stage[q.collect() ? 1 : 2];
    }
    @Override Component stage(double phase) { return phase(order(), order.cycle() * phase - APPROACH); }
    @Override Component inspectionLabel(double phase) {
        var q = order();
        return Component.literal("×" + settled(q, q.cycle() * phase - APPROACH));
    }
    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var q = order();
        double at = frame.phase() * q.cycle() - APPROACH;
        int moved = settled(q, at);
        if (moved != settled) {
            settled = moved;
            depotCount = Component.literal("×" + q.depot(moved));
            wagonCount = Component.literal("×" + q.car(moved));
        }
        int train = at < 0 ? 102 + (int) Math.round(at * 89 / APPROACH)
                : 102 + Math.max(0, (int) Math.round((at - q.work()) * 89 / LEAVE));
        part(g, 10, 30, 0, 16, 25, 23);
        part(g, 169, 30, 30, 16, 25, 23);
        part(g, train - 10, 37, 0, 0, 21, 15);
        if (q.car(moved) > 0) part(g, train - 6, 34, 46, 0, 12, 6);
        g.fill(95, 53, 109, 55, at >= 0 && at < q.work() ? MINT : GOLD);
        // A single head on the transverse detector. Show the return stroke
        // unloaded instead of animating a second item back to its source.
        double u = at >= 1 && at < q.work() ? ((at - 1) % RailBill.PERIOD) / RailBill.PERIOD : 0;
        int x = 69 + (int) Math.round(33 * (1 - Math.abs(2 * u - 1)));
        g.fill(60, 31, 108, 33, 0xFFA7784B);
        g.fill(65, 33, 70, 51, 0xFF465868);
        g.fill(62, 36, 73, 51, INK);
        for (int i = 0; i < Math.min(5, Math.ceilDiv(q.depot(moved), 8)); i++)
            g.fill(64, 48 - 2 * i, 71, 49 - 2 * i, GOLD);
        part(g, x - 4, 30, 70, 0, 9, 7);
        if (u > 0 && q.collect() == (u < .5)) part(g, x - 5, 34, 46, 0, 12, 6);
        g.fill(47, 20, 157, 30, 0xE6152731);
        ProcessArt.text(g, phase(q, at), 102, 21, 106, q.move() == 0 ? SILVER : MINT);
        ProcessArt.text(g, depotCount, 25, 66, 44, GOLD);
        ProcessArt.text(g, wagonCount, 179, 66, 44, MINT);
        ProcessArt.text(g, depot, 25, 80, 44, overKey(0) ? PAPER : GOLD);
        ProcessArt.text(g, wagon, 179, 80, 44, overKey(1) ? PAPER : MINT);
        for (int i = 0; i < 6; i++) {
            int cursor = 62 + 16 * i;
            g.fill(cursor - 3, 66, cursor + 3, 74, INK);
            g.fill(cursor - 2, 67, cursor + 2, 73, i == stop() ? MINT : 0xFF466075);
        }
        ProcessArt.text(g, goal, 102, 80, 92, PAPER);
        ProcessArt.text(g, cost, 113, 97, 52, GOLD);
        ProcessArt.text(g, hold, 171, 97, 52, MINT);
        int pos = 87 + Math.round(110 * frame.phase());
        g.fill(87, 113, pos + 1, 114, GOLD);
        g.fill(pos, 110, pos + 1, 117, PAPER);
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 128, 64);
    }
    private static void bill(ITooltipBuilder tip, Quote q) {
        tip.add(text("wayside.result", q.move(), q.depot(q.move()), q.car(q.move())));
        if (q.move() > 0) tip.add(text("wayside.bill", q.lifts(), EngineeringUnits.energy(q.joules()), q.seconds()));
        else tip.add(text("wayside.free"));
    }
    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var q = order();
        int n = settled(q, phase * q.cycle() - APPROACH);
        tip.add(text("wayside.result", n, q.depot(n), q.car(n)));
    }
    @Override void describeMode(ITooltipBuilder tip, boolean collect, Ratings ignored) {
        tip.add(text(collect ? "wayside.pick_hint" : "wayside.drop_hint"));
        bill(tip, quote(collect));
    }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (x < 82 && y > 93) return;
        var q = order();
        int key = keyAt(x, y);
        if (key == 0) tip.add(text("wayside.bin", q.stock(), STOCK[(stock() + 1) % STOCK.length]));
        else if (key == 1) tip.add(text(q.collect() ? "wayside.target" : "wayside.initial", q.cargo(),
                CARGO[(cargo() + 1) % CARGO.length]));
        else if (regulator(x, y)) tip.add(text("wayside.drag"));
        else tip.add(text("wayside.hint"));
        bill(tip, q);
        tip.add(text("wayside.assume"));
    }
}
