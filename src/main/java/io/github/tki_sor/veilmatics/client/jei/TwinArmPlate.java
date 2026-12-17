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
import io.github.tki_sor.veilmatics.simulation.TandemBill;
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


/// One detector with a separate side of the manifest for each hand.
/// The two arms can finish on different strokes, but share just one launch.
final class TwinArmPlate extends ProcessPlate {
    private static final Identifier PARTS = texture("rail_yard_parts");
    private static final int[] STOCK = {0, 4, 8, 16, 24, 32, 48, 64};
    private static final String[] FIT = {"pair", "arms", "stations", "sensor"};
    private static final TandemBill FIRST = TandemBill.DEFAULT;

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "loading_yoke", "yoke.title", List.of(),
                List.of(stack(Port.TOP, LOADING_YOKE_ITEM.get(), 2),
                        stack(Port.LEFT, WAYSIDE_LOADER_ITEM.get(), 2),
                        stack(Port.REAR, SHUTTLE_DOCK_ITEM.get(), 2),
                        stack(Port.BOTTOM, Items.DETECTOR_RAIL, 1)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN, FIRST.joules(),
                        FIRST.period(), FIRST.period()), text("yoke.lesson"), text("yoke.launch"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < FIT.length; i++) {
            builder.addSlot(CRAFTING_STATION, 4 + i * 20, 97).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("yoke.fit." + FIT[i])));
        }
    }

    TwinArmPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("yoke.swap"), text("yoke.both")), new Track(87, 113, 110));
    }

    private TandemBill q;
    private Component goal, cost, hold;
    private final Component[] stage = {text("wayside.arrive"), text("yoke.exchange"), text("yoke.load"),
            text("wayside.go"), text("wayside.pass"), text("wayside.unloading"), text("wayside.loading")};
    private final Component[] material = {text("yoke.copper"), text("yoke.iron")};
    private final Component[] bins = { Component.empty(), Component.empty() };
    private final int[] count = {-1, -1};
    private int index(int slot) { return preview().setting(slot, slot == 0 ? 1 : 5); }
    private int amount(int slot) { return STOCK[index(slot)]; }
    private int stop() { return preview().setting(2, 2); }
    private TandemBill quote(boolean load) { return new TandemBill(load, amount(0), amount(1), stop()); }
    private TandemBill order() {
        if (q == null || q.loading() != upgraded() || q.copper() != amount(0)
                || q.iron() != amount(1) || q.stop() != stop()) {
            q = quote(upgraded());
            goal = q.floor() == 0 ? text("wayside.all") : text("yoke.dial", q.floor());
            cost = Component.literal(EngineeringUnits.energy(q.joules()));
            hold = q.lifts() == 0 ? stage[4] : Component.literal(time(q));
        }
        return q;
    }
    private static String time(TandemBill q) { return EngineeringUnits.duration(Electrical.seconds(q.dwell())); }
    private void reprice() { preview().cycleTicks(order().period(), now()); }
    @Override void selectUpgrade(boolean both) {
        super.selectUpgrade(both);
        reprice();
    }
    @Override int keyAt(double x, double y) {
        if (y < 32 || y >= 92) return -1;
        return x < 50 ? 0 : x >= 154 ? 1 : -1;
    }
    @Override void pressKey(int key) {
        if (key == 0 || key == 1) preview().settingAt(key, (index(key) + 1) % STOCK.length);
        reprice();
    }
    @Override boolean regulator(double x, double y) { return x >= 50 && x < 154 && y >= 60 && y < 92; }
    @Override void adjust(double x, double y) {
        int dial = Math.clamp(Math.round((x - 62) / 16), 0, 5);
        if (dial != stop()) {
            preview().settingAt(2, dial);
            reprice();
        }
    }
    private static double at(TandemBill q, double phase) { return phase * q.period() - TandemBill.APPROACH; }
    @Override Component stage(double phase) {
        var order = order();
        double t = at(order, phase);
        if (order.lifts() == 0) return stage[4];
        if (t < 0) return stage[0];
        if (t >= order.dwell()) return stage[3];
        if (order.moving(true, t) && order.moving(false, t)) return stage[order.loading() ? 2 : 1];
        return stage[!order.loading() && order.moving(false, t) ? 5 : 6];
    }
    @Override Component inspectionLabel(double phase) {
        var order = order();
        double t = at(order, phase);
        return Component.literal(order.settled(false, t) + " / " + order.settled(true, t));
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var order = order();
        double t = at(order, frame.phase());
        int train = t < 0 ? 102 + (int)Math.round(t * 89 / TandemBill.APPROACH)
                : 102 + Math.max(0, (int)Math.round((t - order.dwell()) * 89 / 31));
        part(g, 10, 30, 0, 16, 25, 23);
        part(g, 169, 30, 30, 16, 25, 23);
        part(g, train-10, 37, 0, 0, 21, 15);
        g.fill(95, 53, 109, 55, t >= 0 && t < order.dwell() ? MINT : GOLD);
        g.fill(57, 30, 147, 33, 0xFF956342);
        g.fill(58, 30, 146, 31, 0xFFE8B97C);
        g.fill(100, 30, 104, 33, GOLD);
        for (int i = 0; i < 2; i++) {
            boolean second = i == 1;
            int sign = second ? 1 : -1;
            int tint = second ? MINT : GOLD;
            int tower = 102 + sign * 40;
            int held = order.depot(second, t);
            if (held != count[i]) {
                count[i] = held;
                bins[i] = Component.literal("×" + held);
            }
            g.fill(tower-3, 33, tower+3, 53, 0xFF475D68);
            g.fill(tower-6, 38, tower+6, 52, INK);
            int bars = Math.min(6, Math.ceilDiv(held, 8));
            for (int k = 0; k < bars; k++) g.fill(tower-4, 50-2*k, tower+4, 51-2*k, tint);
            int x = tower;
            if (order.moving(second, t)) x -= Math.round(sign * 35 * order.reach(t));
            part(g, x-4, 30, 70, 0, 9, 7);
            if (order.held(second, t)) piece(g, x, 37, second);
            if (order.aboard(second, t) > 0) piece(g, train + sign * 4, 41, second);
            int label = second ? 179 : 25;
            ProcessArt.text(g, bins[i], label, 66, 44, tint);
            ProcessArt.text(g, material[i], label, 80, 44, overKey(i) ? PAPER : tint);
        }
        g.fill(47, 20, 157, 30, 0xE6152731);
        ProcessArt.text(g, stage(frame.phase()), 102, 21, 106, order.lifts() == 0 ? SILVER : MINT);
        for (int i = 0; i < 6; i++) {
            int cursor = 62 + 16 * i;
            g.fill(cursor-3, 66, cursor+3, 74, INK);
            g.fill(cursor-2, 67, cursor+2, 73, i == stop() ? MINT : 0xFF466075);
        }
        ProcessArt.text(g, goal, 102, 80, 94, PAPER);
        ProcessArt.text(g, cost, 113, 97, 52, GOLD);
        ProcessArt.text(g, hold, 171, 97, 52, MINT);
        int pos = 87 + Math.round(110 * frame.phase());
        g.fill(87, 113, pos+1, 114, GOLD);
        g.fill(pos, 110, pos+1, 117, PAPER);
    }

    private static void piece(GuiGraphicsExtractor g, int x, int y, boolean iron) {
        g.fill(x-4, y, x+4, y+4, INK);
        g.fill(x-3, y, x+3, y+3, iron ? 0xFF7D94A9 : 0xFFB36945);
        g.fill(x-2, y, x+3, y+1, iron ? 0xFFE6FCF8 : 0xFFFFCE87);
    }
    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 128, 64);
    }
    private static void bill(ITooltipBuilder tip, TandemBill order) {
        tip.add(text("yoke.pieces", order.pieces(false), order.pieces(true)));
        if (order.lifts() == 0) tip.add(text("wayside.free"));
        else tip.add(text("wayside.bill", order.lifts(), EngineeringUnits.energy(order.joules()), time(order)));
    }
    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var order = order();
        double t = at(order, phase);
        tip.add(text("yoke.cargo", order.aboard(false, t), order.aboard(true, t)));
    }
    @Override void describeMode(ITooltipBuilder tip, boolean load, Ratings ignored) {
        tip.add(text(load ? "yoke.both_hint" : "yoke.swap_hint"));
        bill(tip, quote(load));
    }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (x < 82 && y > 93) return;
        var order = order();
        int key = keyAt(x, y);
        if (key >= 0) tip.add(text("wayside.bin", amount(key), STOCK[(index(key)+1) % STOCK.length]));
        else if (regulator(x, y)) tip.add(text("yoke.drag"));
        else tip.add(text("yoke.hint"));
        bill(tip, order);
        tip.add(text("yoke.assume"));
    }
}
