package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.FreightPlate.icon;
import static io.github.tki_sor.veilmatics.client.jei.FreightPlate.rollers;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.client.StockSurvey;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/// A shelf takes a shipment and asks for exactly its lost stock.
/// Solid pips are already on the shelf. Copper collars follow the live
/// carts, so neither a second request nor a second count is implied.
final class RestockPlate extends ProcessPlate {
    private static final int STEP = BeltTransfer.STANDARD_TICKS;
    private static final int RUN = 4, PITCH = STEP * 2;
    private static final int LAG = RUN * STEP, TAKE = 12, SETTLE = 24;
    private static final int ENTRY = 43, EXIT = 162, DECK = 68;
    private static final int RIM = 0xff50717b, FRAME = 0xff1b3440, COPPER = 0xffbf7442;
    private static final int[] GOALS = {4, 8, 16};
    private static final int[] DRAW = {1, 4, 8};
    private final ItemStack gear = STEEL_GEAR.get().getDefaultInstance();
    private final Component[] numerals = new Component[17];

    private static Component say(String key, Object... args) {
        return MachineRecipe.text("reorder." + key, args);
    }

    static MachineRecipe recipe() {
        return MachineRecipes.card(Machine.WAREHOUSING, "restock", "reorder.title", List.of(), List.of(
                stack(Port.TOP, RESTOCK_GAUGE_ITEM.get(), 1), stack(Port.RIGHT, WORKS_CRATE_ITEM.get(), 1),
                stack(Port.LEFT, WORKS_CRATE_ITEM.get(), 1), stack(Port.FRONT, DEMAND_FEEDER_ITEM.get(), 1),
                stack(Port.BOTTOM, BELT_ITEM.get(), RUN)), List.of(), ProcessStats.unpowered(length(4)),
                say("connect"), say("select"));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        var kept = recipe.kept();
        retained(b, kept.get(0), 179, 42, say("select"));
        retained(b, kept.get(1), 179, 60, say("bin"));
        retained(b, kept.get(2), 5, 60, say("donor"));
        retained(b, kept.get(3), 24, 60, say("source"));
        retained(b, kept.get(4), 91, 73, say("lane"));
    }

    RestockPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(7, 112, 61));
        for (int i = 0; i < numerals.length; i++) numerals[i] = Component.literal(Integer.toString(i));
    }

    private int setting() { return preview().setting(0, 1); }
    private int draw() { return preview().setting(1, 1); }
    private int goal() { return GOALS[setting()]; }
    private int taken() { return Math.min(DRAW[draw()], goal()); }
    private static int length(int n) { return TAKE + LAG + (n - 1) * PITCH + SETTLE; }
    private static int passed(int age, int n) {
        return age < 0 ? 0 : Math.min(n, 1 + age / PITCH);
    }

    @Override boolean stalled() { return preview().order != null; }

    @Override int keyAt(double x, double y) {
        if (x >= 3 && x < 42 && y >= 41 && y < 57) return 6;
        if (stalled()) return -1;
        if (y < 22 || y >= 38) return -1;
        if (x >= 40 && x < 100) {
            int at = (int) ((x - 40) / 20);
            return DRAW[at] <= goal() ? at + 3 : -1;
        }
        if (x >= 140 && x < 200) return (int) ((x - 140) / 20);
        return -1;
    }

    @Override void pressKey(int key) {
        if (key == 6) {
            preview().order = stalled() ? null : StockSurvey.measured();
            return;
        }
        preview().settingAt(key >= 3 ? 1 : 0, key % 3);
        if (DRAW[draw()] > goal()) preview().settingAt(1, 1);
        long at = now();
        preview().cycleTicks(length(taken()), at);
        preview().seek(0, at);
        preview().togglePause(at);
    }

    @Override Component stage(double progress) {
        int n = taken();
        int t = (int) (progress * length(n)) - TAKE;
        if (t < 0) return say("withdraw");
        if (passed(t - LAG, n) == n) return say("full");
        return say(passed(t, n) == n ? "booked" : "take");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (key == 6) tip.add(say(stalled() ? "return" : !StockSurvey.available() ? "probe" : "inspect"));
        else if (stalled()) {
            tip.add(say("reading", preview().order.item().getDefaultInstance().getHoverName()));
            tip.add(say("receipts"));
        } else if (key >= 3) tip.add(say("order", Math.min(goal(), DRAW[key - 3])));
        else if (key >= 0) tip.add(say("select"));
        else if (y >= 85 && x >= 73) tip.add(say("receipts"));
        else if (y >= 40 && y <= 81) tip.add(say(x <= 40 ? "donor" : x < EXIT ? "lane" : "bin"));
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff12232b);
        g.fill(3, 41, 201, 84, 0xff152e38);
        for (int x = ENTRY; x < EXIT; x += 30) {
            g.fill(x, 49, x + 1, 82, FRAME);
            g.fill(x, 74, x + 2, 82, RIM);
            g.fill(x - 2, 81, x + 4, 82, RIM);
        }
        g.fill(4, 58, 41, 78, INK);
        g.fill(4, 77, 41, 78, COPPER);
        g.fill(5, 79, 40, 81, RIM);
        g.fill(176, 58, 198, 79, INK);
        g.fill(176, 77, 198, 78, COPPER);
        g.fill(172, 79, 200, 81, RIM);
        g.fill(74, 87, 201, 119, INK);
    }

    private void dial(GuiGraphicsExtractor g, int x, int key, int current, int value, int active) {
        int edge = overKey(key) ? PAPER : key % 3 == current ? active : RIM;
        g.fill(x, 22, x + 19, 38, edge);
        g.fill(x + 1, 23, x + 18, 36, key % 3 == current ? FRAME : INK);
        text(g, numerals[value], x + 9, 25, 16, key % 3 == current ? PAPER : SILVER);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var order = preview().order;
        boolean ready = order != null || StockSurvey.available();
        g.fill(3, 41, 42, 57, ready ? overKey(6) ? PAPER : GOLD : RIM);
        g.fill(4, 42, 41, 56, INK);
        text(g, say(order == null ? "meter" : "model"), 22, 45, 35, ready ? PAPER : SILVER);
        if (order != null) {
            read(g, order);
            return;
        }
        int n = taken();
        float time = frame.phase() * length(n) - TAKE;
        int now = (int) Math.floor(time);
        int sent = passed(now, n), received = passed(now - LAG, n);
        int stock = goal() - n + received;
        int onRoute = sent - received;
        text(g, say("out"), 21, 25, 35, GOLD);
        text(g, say("target"), 120, 25, 35, MINT);
        for (int i = 0; i < GOALS.length; i++) {
            if (DRAW[i] <= goal()) dial(g, 40 + 20 * i, i + 3, draw(), DRAW[i], GOLD);
            dial(g, 140 + 20 * i, i, setting(), GOALS[i], MINT);
        }

        int active = onRoute > 0 ? MINT : RIM;
        rollers(g, ENTRY, DECK, EXIT - ENTRY, 0, onRoute > 0, (int) Math.max(0, time));
        g.fill(ENTRY, DECK - 5, EXIT, DECK - 4, active);
        g.fill(ENTRY, DECK + 5, 90, DECK + 6, active);
        g.fill(108, DECK + 5, EXIT, DECK + 6, active);
        for (int i = 0; i < 3; i++) g.fill(EXIT + 3 + i, 64 + i, EXIT + 5 + i, 71 - i, active);
        for (int i = received; i < sent; i++) {
            float f = (time - i * PITCH) / LAG;
            float x = ENTRY + (EXIT - ENTRY) * f;
            g.fill((int) x - 4, 61, (int) x + 5, 63, COPPER);
            icon(g, gear, x, 55, 14);
        }
        tally(g, gear, goal(), stock, onRoute);
        ProcessIndicators.rail(g, 7, 112, 61, frame.phase(), MINT);
    }

    /// A reading belongs to a single server sample. No invented cart positions,
    /// source inventories, rates or dates on the demonstration's four decks.
    private void read(GuiGraphicsExtractor g, StockSurvey.Count order) {
        var sample = order.item().getDefaultInstance();
        icon(g, sample, 13, 29, 16);
        text(g, sample.getHoverName(), 78, 25, 109, PAPER);
        g.fill(139, 22, 200, 38, FRAME);
        text(g, say("quota", order.target()), 169, 25, 56, MINT);
        int left = order.target() - order.received() - order.due();
        String state = order.stopped() ? "stopped" : order.received() == order.target() ? "full"
                : left > 0 ? "short" : "booked";
        text(g, say(state), 106, 47, 118, order.stopped() ? GOLD : PAPER);
        rollers(g, ENTRY, DECK, EXIT - ENTRY, 0, false, 0);
        if (order.due() > 0) {
            g.fill(ENTRY, DECK - 6, EXIT, DECK - 4, GOLD);
            for (int i = 0; i < 4; i++) g.fill(EXIT + 2 + i, 64 + i, EXIT + 4 + i, 72 - i, GOLD);
        }
        tally(g, sample, order.target(), order.received(), order.due());
        text(g, say("stamp"), 36, 108, 60, SILVER);
    }

    private static void tally(GuiGraphicsExtractor g, ItemStack sample, int target, int stock, int due) {
        // Solid metal means received, a copper rim means reserved. Large
        // orders keep a continuous gauge instead of illegible subpixel pips.
        int rows = target <= 20 ? target : 1;
        for (int i = 0; i < rows; i++) {
            int x = 82 + i * 112 / rows, end = 81 + (i + 1) * 112 / rows;
            int color = target > 20 ? RIM : i < stock ? MINT : i < stock + due ? GOLD : RIM;
            g.fill(x, 103, end, 115, color);
            if (color != MINT) g.fill(x + 1, 104, end - 1, 114, INK);
        }
        if (target > 20) {
            int edge = 82 + 111 * stock / target, end = 82 + 111 * (stock + due) / target;
            if (stock > 0) g.fill(82, 103, edge, 115, MINT);
            if (due > 0) {
                g.fill(edge, 103, end, 115, GOLD);
                if (end - edge > 2) g.fill(edge + 1, 104, end - 1, 114, INK);
            }
        }
        int need = target - stock - due;
        text(g, say("settled", stock, target), 110, 90, 69, MINT);
        text(g, say("due", due), 173, 90, 49, GOLD);
        icon(g, sample, 14, 94, 15);
        text(g, say("left", need), 47, 90, 48, need > 0 ? PAPER : SILVER);
    }
}
