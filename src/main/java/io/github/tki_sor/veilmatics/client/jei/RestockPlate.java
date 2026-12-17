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
import io.github.tki_sor.veilmatics.server.RestockReceipt;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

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

    private boolean model() { return !stalled() && preview().setting(3, 0) == 1; }

    private boolean machining() { return !stalled() && preview().setting(3, 0) == 2; }
    private StockWorkshop line() { return StockWorkshop.line(preview().setting(4, 0)); }
    private int duration() {
        return machining() ? TAKE + line().span(taken()) + SETTLE : length(model() ? StockSheet.LOAD : taken());
    }

    @Override Component displayTitle() { return machining() ? line().title() : super.displayTitle(); }

    private @Nullable RestockReceipt sheet() {
        var order = preview().order;
        if (order != null) return order.kit();
        if (!model()) return null;
        int age = (int) (preview().frame(now()).phase() * length(StockSheet.LOAD)) - TAKE;
        return trial(age);
    }

    private static RestockReceipt trial(int age) {
        return StockSheet.example(passed(age, StockSheet.LOAD), passed(age - LAG, StockSheet.LOAD));
    }

    @Override int keyAt(double x, double y) {
        if (x >= 3 && x < 42 && y >= 41 && y < 57) return 6;
        if (!stalled() && x >= 111 && x < 174 && y >= 72 && y < 85) return 19;
        if (!stalled() && !model() && x >= 44 && x < 88 && y >= 72 && y < 85) return 20;
        if (machining()) {
            int setup = StockWorkshop.pick(x, y);
            if (setup >= 0) return 21 + setup;
        }
        var sheet = sheet();
        if (sheet != null) {
            int cell = StockSheet.hit(sheet.rows().size(), x, y);
            return cell < 0 ? -1 : cell + 7;
        }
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
            var order = stalled() ? null : StockSurvey.measured();
            preview().order = order;
            preview().settingAt(2, order != null && order.kit() != null ? order.kit().limiting() : 2);
            return;
        }
        if (key >= 21) preview().settingAt(4, key - 21);
        else if (key == 20) preview().settingAt(3, machining() ? 0 : 2);
        else if (key == 19) {
            preview().settingAt(2, 2);
            preview().settingAt(3, model() ? 0 : 1);
        } else if (key >= 7) {
            preview().settingAt(2, key - 7);
            return;
        } else {
            preview().settingAt(key >= 3 ? 1 : 0, key % 3);
            if (DRAW[draw()] > goal()) preview().settingAt(1, 1);
        }
        long at = now();
        preview().cycleTicks(duration(), at);
        preview().seek(0, at);
        preview().togglePause(at);
    }

    @Override Component stage(double progress) {
        if (machining()) return line().stage((int) (progress * duration()) - TAKE, taken());
        int n = model() ? StockSheet.LOAD : taken();
        int t = (int) (progress * length(n)) - TAKE;
        if (t < 0) return say("withdraw");
        if (passed(t - LAG, n) == n) return say("full");
        return say(passed(t, n) == n ? "booked" : "take");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        var sheet = sheet();
        if (key == 6) {
            if (stalled()) tip.add(say(preview().setting(3, 0) == 1 ? "back_kit" : preview().setting(3, 0) == 2 ? "back_mill" : "return"));
            else tip.add(say(!StockSurvey.available() ? "probe" : "inspect"));
        } else if (key == 20) {
            tip.add(say(machining() ? "return" : "workshop"));
            tip.add(say("forecast"));
        } else if (key >= 21) {
            StockWorkshop.line(key - 21).describe(tip);
        } else if (key == 19) {
            tip.add(say(model() ? "return" : "try_kit"));
            tip.add(say("make_kit"));
        } else if (sheet != null) {
            int index = key >= 7 ? key - 7 : focus(sheet);
            var row = sheet.rows().get(index);
            tip.add(row.item().getDefaultInstance().getHoverName());
            tip.add(say("units", row.target() / sheet.sets(), row.target()));
            tip.add(say("count", row.received(), row.due(), row.gap()));
            if (index == sheet.limiting() && row.received() < row.target()) tip.add(say("rarest"));
            if (sheet.tight()) tip.add(say("full_bay"));
            if (key >= 7) tip.add(say("select_part"));
            else tip.add(say(stalled() ? "stamp" : "make_kit"));
        } else if (stalled()) {
            tip.add(say("reading", preview().order.item().getDefaultInstance().getHoverName()));
            tip.add(say("receipts"));
        } else if (key >= 3) tip.add(say("order", Math.min(goal(), DRAW[key - 3])));
        else if (key >= 0) tip.add(say("select"));
        else if (machining() && y >= 40 && y < 72 && x > 42 && x < EXIT) line().describe(tip);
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
        if (order == null) {
            g.fill(111, 72, 174, 85, overKey(19) ? PAPER : COPPER);
            g.fill(112, 73, 173, 84, INK);
            text(g, say(model() ? "one" : "many"), 142, 74, 58, GOLD);
            if (!model()) {
                g.fill(44, 72, 88, 85, overKey(20) ? PAPER : MINT);
                g.fill(45, 73, 87, 84, INK);
                text(g, say(machining() ? "direct" : "shape"), 66, 74, 40, MINT);
            }
        }
        if (model()) {
            int age = (int) (frame.phase() * length(StockSheet.LOAD)) - TAKE;
            drawer(g, trial(age), false);
            ProcessIndicators.rail(g, 7, 112, 61, frame.phase(), MINT);
            return;
        }
        if (order != null) {
            if (order.kit() != null) drawer(g, order.kit(), order.stopped());
            else read(g, order);
            return;
        }
        int n = taken();
        float time = frame.phase() * duration() - TAKE;
        int now = (int) Math.floor(time);
        int sent = machining() ? line().sent(now, n) : passed(now, n);
        int received = machining() ? line().arrived(now, n) : passed(now - LAG, n);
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
        g.fill(88, DECK + 5, 90, DECK + 6, active);
        g.fill(108, DECK + 5, 111, DECK + 6, active);
        for (int i = 0; i < 3; i++) g.fill(EXIT + 3 + i, 64 + i, EXIT + 5 + i, 71 - i, active);
        if (machining()) {
            line().draw(g, time, sent, received);
            tally(g, ItemStack.EMPTY, goal(), stock, onRoute);
            line().selector(g, overKey(21) ? 0 : overKey(22) ? 1 : overKey(23) ? 2 : -1);
            ProcessIndicators.rail(g, 7, 112, 61, frame.phase(), MINT);
            return;
        }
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

    private int focus(RestockReceipt sheet) {
        return Math.clamp(preview().setting(2, sheet.limiting()), 0, sheet.rows().size() - 1);
    }

    private void drawer(GuiGraphicsExtractor g, RestockReceipt sheet, boolean paused) {
        var selected = focus(sheet);
        var row = sheet.rows().get(selected);
        var sample = row.item().getDefaultInstance();
        int hover = -1;
        for (int i = 0; i < sheet.rows().size(); i++) if (overKey(7 + i)) hover = i;
        g.fill(3, 22, 78, 37, FRAME);
        int ink = sheet.ready() == sheet.sets() ? MINT : GOLD;
        text(g, say("sets", sheet.ready(), sheet.sets()), 40, 25, 70, ink);
        text(g, sample.getHoverName(), 140, 25, 116, PAPER);
        StockSheet.draw(g, sheet, selected, hover);
        if (stalled()) {
            String state = paused ? "stopped" : sheet.tight() ? "packed" : row.received() == row.target()
                    ? "full" : row.gap() > 0 ? "short" : "booked";
            text(g, say(state), 143, 74, 60, paused || sheet.tight() ? GOLD : PAPER);
            text(g, say("stamp"), 36, 108, 60, SILVER);
        }
        tally(g, sample, row.target(), row.received(), row.due());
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
        if (!sample.isEmpty()) {
            icon(g, sample, 14, 94, 15);
            text(g, say("left", need), 47, 90, 48, need > 0 ? PAPER : SILVER);
        }
    }
}
