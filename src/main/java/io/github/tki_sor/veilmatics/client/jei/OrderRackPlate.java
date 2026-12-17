package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine.WAREHOUSING;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.AssemblyClock.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// Three printed orders, four paid batches and one shared bin. Intermediate
/// stock is shown on the shelf but never registered as a second JEI yield.
final class OrderRackPlate extends ProcessPlate {
    private static final int EDGE = 0xff3a5861, DECK = 0xff1b3440, BRASS = 0xffb37348;
    private static final String[] FITTINGS = {"paper", "rack", "changer", "table", "aligner", "bridge", "grip"};
    private static final int[] STATIONS = {5, 24, 43, 73, 92, 111, 130};
    private static final int[] TARGETS = {4, 6, 2};
    private static final int[][] STOCK = {{0, 0, 0}, {4, 0, 0}, {2, 6, 0}, {1, 4, 1}, {0, 2, 2}};
    private static final int[][] DRAW = {{0, 0}, {2, 0}, {1, 2}, {1, 2}};
    // Iron, copper and planks come from the supply bin. Only the last two
    // codes can be picked back out of the outlet by the overhead jaw.
    private static final String[] PATTERN = {"   ICI   ", "PPPACA   ", " C BAB   "};
    private static final Component[] COUNTS = new Component[7], ENERGY = new Component[5];
    private static final Component[] RUN = new Component[4], PHASE = new Component[4];
    static {
        for (int i = 0; i < COUNTS.length; i++) COUNTS[i] = Component.literal("×" + i);
        for (int i = 0; i < ENERGY.length; i++) ENERGY[i] = Component.literal(EngineeringUnits.energy(BATCH_J * i));
        for (int i = 0; i < RUN.length; i++) {
            RUN[i] = Component.literal((i + 1) + "/4");
            PHASE[i] = label("step" + (i + 1));
        }
    }

    private static Component label(String key, Object... args) {
        return MachineRecipe.text("order_rack." + key, args);
    }

    static MachineRecipe recipe() {
        return card(WAREHOUSING, "order_rack", "order_rack.title",
                List.of(stack(LEFT, Items.IRON_INGOT, 2), stack(TOP, Items.COPPER_INGOT, 4),
                        stack(RIGHT, Items.OAK_PLANKS, 3)),
                List.of(stack(TOP, SITE_DOCKET.get(), 1), stack(TOP, ORDER_RACK_ITEM.get(), 1),
                        stack(REAR, DIE_DRUM_ITEM.get(), 1), stack(FRONT, JIG_TABLE_ITEM.get(), 1),
                        stack(LEFT, LOCATOR_TABLE_ITEM.get(), 1), stack(TOP, ASSEMBLY_GANTRY_ITEM.get(), 1),
                        stack(RIGHT, STOCK_GRIP_ITEM.get(), 1)),
                List.of(stack(FRONT, SPLITTER_ITEM.get(), 2), stack(FRONT, BELT_ITEM.get(), 2)),
                new ProcessStats(ProcessStats.Power.GRID_IN, 4 * BATCH_J, 4 * cycleTicks(true), 0),
                label("queue"), label("reuse"));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < STATIONS.length; i++)
            b.addSlot(CRAFTING_STATION, STATIONS[i], 22).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(label(FITTINGS[i])));
        for (int i = 0; i < recipe.inputs().size(); i++)
            b.addSlot(INPUT, 5 + 19 * i, 95).addItemStacks(recipe.inputs().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(label("supply")));
        for (int i = 0; i < recipe.outputs().size(); i++)
            b.addSlot(OUTPUT, 164 + 19 * i, 95).addItemStacks(recipe.outputs().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(label(i == 0 ? "finished" : "spare")));
    }

    private static void rim(GuiGraphicsExtractor g, int x, int y, int tint) {
        g.fill(x - 1, y - 1, x + 17, y + 17, INK);
        g.fill(x, y + 16, x + 16, y + 17, tint);
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff11242b);
        g.fill(0, 19, 204, 40, DECK);
        for (int x : STATIONS) rim(g, x, 22, x < 60 ? BRASS : EDGE);
        for (int i = 0; i < 3; i++) rim(g, 5 + 19 * i, 95, BRASS);
        for (int i = 0; i < 2; i++) rim(g, 164 + 19 * i, 95, MINT);
        g.fill(62, 29, 69, 31, GOLD);
        for (int d = 0; d < 3; d++) g.fill(66 + d, 27 + d, 67 + d, 33 - d, GOLD);
        g.fill(149, 23, 150, 37, EDGE);
        g.fill(153, 42, 200, 93, EDGE);
        for (int i = 0; i < 3; i++) {
            int y = 43 + i * 17;
            g.fill(155, y, 198, y + 15, INK);
            g.fill(155, y + 15, 198, y + 16, DECK);
        }
        g.fill(63, 44, 141, 47, EDGE);
        g.fill(63, 87, 141, 90, EDGE);
        g.fill(65, 46, 139, 88, DECK);
        for (int i = 0; i < 9; i++) {
            int x = 81 + i % 3 * 14, y = 46 + i / 3 * 14;
            g.fill(x, y, x + 13, y + 13, INK);
        }
    }

    private final ItemStack[] articles = {SHAFT_ITEM.get().getDefaultInstance(), BELT_ITEM.get().getDefaultInstance(),
            SPLITTER_ITEM.get().getDefaultInstance()};
    private final ItemStack[] feed = {new ItemStack(Items.IRON_INGOT), new ItemStack(Items.COPPER_INGOT),
            new ItemStack(Items.OAK_PLANKS), articles[0], articles[1]};

    OrderRackPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(8, 116, 188));
        // Stretch handoffs for inspection. Machine ratings above still price
        // four real strokes, independent of the length of the player's bridge.
        restore(new ProcessPreview(240, 0, now()));
    }

    private static int batch(double phase) { return Math.min(3, (int) (phase * 4)); }

    @Override int keyAt(double x, double y) {
        return x >= 3 && x < 52 && y >= 42 && y < 93 ? (int) (y - 42) / 17 : -1;
    }

    @Override void pressKey(int key) {
        if (key < 0 || key >= 3) return;
        long now = now();
        preview().seek(key * .25, now);
        if (preview().paused()) preview().togglePause(now);
    }

    @Override Component stage(double phase) { return PHASE[batch(phase)]; }
    @Override Component inspectionLabel(double phase) { return RUN[batch(phase)]; }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (key >= 0) {
            tip.add(PHASE[key]);
            if (key == 2) tip.add(PHASE[3]);
            tip.add(label("replay"));
        } else if (y < 40 && x >= 150) tip.add(label("work", ENERGY[4]));
        else if (y >= 40 && y < 94 && x >= 153) tip.add(label("reuse"));
        else if (x >= 60 && x < 153 && y >= 40 && y < 112) {
            tip.add(stage(preview().frame(now()).phase()));
            tip.add(label("work", ENERGY[4]));
        }
    }

    private static void part(GuiGraphicsExtractor g, ItemStack item, float x, float y, int px) {
        var matrix = g.pose();
        matrix.pushMatrix();
        matrix.translate(x - px * .5f, y - px * .5f);
        matrix.scale(px / 16F, px / 16F);
        g.item(item, 0, 0);
        matrix.popMatrix();
    }

    private static float blend(float t, float from, float to) {
        float u = Math.clamp((t - from) / (to - from), 0, 1);
        return u * u * (3 - 2 * u);
    }

    private void slip(GuiGraphicsExtractor g, int i, int order, boolean signed) {
        int y = 42 + i * 17;
        boolean now = order == i && !signed, done = order > i || order == i && signed;
        int x = now || overKey(i) ? 8 : 4;
        int tint = overKey(i) ? PAPER : now ? GOLD : done ? MINT : EDGE;
        g.fill(x, y, x + 42, y + 16, tint);
        g.fill(x + 2, y + 1, x + 42, y + 15, now ? 0xff53392a : done ? 0xff173b3d : DECK);
        g.fill(x + 38, y, x + 42, y + 4, INK);
        g.fill(x + 38, y + 2, x + 40, y + 4, tint);
        if (done) {
            g.fill(x + 3, y + 7, x + 5, y + 9, MINT);
            for (int k = 0; k < 4; k++) g.fill(x + 5 + k, y + 8 - k, x + 6 + k, y + 10 - k, MINT);
        }
        part(g, articles[i], x + 16, y + 8, 14);
        text(g, COUNTS[TARGETS[i]], x + 31, y + 4, 16, now ? PAPER : SILVER);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        int batch = batch(frame.phase()), order = Math.min(batch, 2);
        float t = frame.phase() * 4 - batch;
        boolean sent = t >= .87f, drawn = t >= .10f;
        int done = sent ? batch + 1 : batch;
        text(g, ENERGY[done], 177, 25, 43, PAPER);
        for (int i = 0; i < 4; i++)
            g.fill(156 + i*11, 36, 165 + i*11, 37, i < done ? MINT : i == batch ? GOLD : EDGE);
        for (int i = 0; i < 3; i++) {
            slip(g, i, order, sent && batch != 2);
            int pull = drawn && !sent && i < 2 ? DRAW[batch][i] : 0;
            int n = STOCK[done][i] - pull, center = 50 + i * 17;
            if (n > 0) part(g, articles[i], 164, center, 14);
            else g.fill(161, center, 167, center + 1, EDGE);
            text(g, COUNTS[n], 185, center - 4, 22, n == 0 ? EDGE : sent && i == order ? MINT : PAPER);
            if (pull > 0) g.fill(153, center - 5, 155, center + 5, GOLD);
        }
        float enter = blend(t, .10f, .34f), exit = blend(t, .65f, .87f);
        String grid = PATTERN[order];
        if (drawn && t < .60f) for (int i = 0; i < grid.length(); i++) {
            int pick = switch (grid.charAt(i)) {
                case 'I' -> 0; case 'C' -> 1; case 'P' -> 2;
                case 'A' -> 3; case 'B' -> 4; default -> -1;
            };
            if (pick < 0) continue;
            float toX = 87 + i % 3 * 14, toY = 52 + i / 3 * 14;
            int fromX = pick < 3 ? 13 + pick * 19 : 164;
            int fromY = pick < 3 ? 103 : 50 + (pick - 3) * 17;
            part(g, feed[pick], fromX + (toX - fromX) * enter,
                    fromY + (toY - fromY) * enter - 32 * enter * (1 - enter), 12);
        }
        int travel = Math.round(21 * (blend(t, .43f, .55f) - blend(t, .60f, .71f)));
        for (int side = -1; side <= 1; side += 2) {
            int jaw = 102 + side * (31 - travel);
            g.fill(jaw - 2, 45, jaw + 2, 89, BRASS);
            g.fill(jaw - 1, 47, jaw, 86, GOLD);
            g.fill(jaw - 2, 63, jaw + 2, 70, t > .43f && t < .65f ? MINT : EDGE);
        }
        if (t >= .60f && !sent) {
            float x = 101 + 63 * exit, y = 66 + (50 + order * 17 - 66) * exit;
            part(g, articles[order], x, y, 16);
        }
        // The copper rack below the die fills on each stroke. The small
        // break between strokes 3 and 4 belongs to the same paper order.
        for (int i = 0; i < 4; i++) {
            int left = 67 + 22 * i, size = i < done ? 19 : i == batch ? Math.round(19 * blend(t, 0, .87f)) : 0;
            g.fill(left, 100, left + 19, 105, EDGE);
            if (size > 0) g.fill(left, 100, left + size, 105, i < done ? MINT : GOLD);
        }
        g.fill(111, 107, 152, 108, BRASS);
    }
}
