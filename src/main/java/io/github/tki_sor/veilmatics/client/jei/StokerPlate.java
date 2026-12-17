package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.FuelPriority;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// A rewindable dry run with six pieces of fuel. Drag a bunker to change
/// its initial stock. Copper ticks count pieces already promised to the leg.
final class StokerPlate extends ProcessPlate {
    private static final int BATCH = 6, TRAVEL = 3, CLOCK = BATCH + TRAVEL;
    private static final int RIM = 0xff496773, PANEL = 0xff1b3440, COPPER = 0xff99623e;
    private static final int HUB = 75, Y = 66, X = 126;
    private static final int[] OUTLET = {Y, Y - 30, Y + 30};
    private static final int[] START = {0, 4, 2};
    private static final Component[] NUMBERS = new Component[BATCH * 2 + 1];

    static {
        for (int i = 0; i < NUMBERS.length; ++i) NUMBERS[i] = Component.literal(Integer.toString(i));
    }

    static MachineRecipe lesson() {
        return MachineRecipes.card(Machine.CARBONIZATION, "stoker", "stoker.title",
                List.of(new Stack(Port.REAR, List.of(Items.CHARCOAL, Items.COAL), BATCH)),
                List.of(stack(Port.TOP, FUEL_BALANCER_ITEM.get(), 1), stack(Port.BOTTOM, SPLITTER_ITEM.get(), 1),
                        stack(Port.FRONT, STEAM_GENERATOR_ITEM.get(), 1)), List.of(),
                ProcessStats.unpowered(CLOCK * BeltTransfer.STANDARD_TICKS), say("mount"), say("route"));
    }

    private static Component say(String name, Object... args) { return MachineRecipe.text("stoker." + name, args); }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe card, long bucket) {
        ProcessIndicators.stack(b, INPUT, card.inputs().getFirst(), 12, Y - 8, say("route"));
        retained(b, card.kept().getFirst(), 42, 28, say("mount"));
        retained(b, card.kept().get(1), HUB - 8, Y - 8, say("split"));
        for (int y : OUTLET) retained(b, card.kept().get(2), 176, y - 8, say("reserve"));
    }

    private final int[] itinerary = new int[BATCH];
    private final int[] placed = new int[3], moving = new int[3];
    private int drag = -1;

    StokerPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(37, 112, 130));
        route();
    }

    private int start(int port) { return preview().setting(port, START[port]); }

    private void route() {
        int[] reserved = { start(0), start(1), start(2) };
        int cursor = 0;
        for (int i = 0; i < BATCH; ++i) {
            int leg = itinerary[i] = FuelPriority.choose(reserved, cursor);
            ++reserved[leg];
            cursor = (leg + 1) % 3;
        }
    }

    private static int bin(double x, double y) {
        for (int i = 0; i < 3; i++) if (inside(x, y, X - 3, OUTLET[i] - 10, 48, 21)) return i;
        return -1;
    }

    @Override boolean regulator(double x, double y) { return bin(x, y) >= 0; }
    @Override void beginAdjust(double x, double y) { drag = bin(x, y); adjust(x, y); }
    @Override void adjust(double x, double y) {
        if (drag < 0) return;
        int n = (int) Math.round(Math.clamp((x - X) / 30, 0, 1) * BATCH);
        if (n == start(drag)) return;
        preview().settingAt(drag, n);
        route();
        if (!preview().paused()) {
            long now = now();
            preview().seek(0, now);
            preview().togglePause(now);
        }
    }

    @Override Component stage(double phase) {
        return say("progress", Math.clamp((int) (CLOCK * phase), 0, BATCH), BATCH);
    }

    private static void socket(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 11, y - 11, x + 11, y + 11, RIM);
        g.fill(x - 10, y - 10, x + 10, y + 10, INK);
    }

    private static void lane(GuiGraphicsExtractor g, int from, int to, int y) {
        g.fill(from, y - 5, to, y + 5, RIM);
        g.fill(from, y - 4, to, y + 4, INK);
        for (int x = from + 2; x < to - 1; x += 5) g.fill(x, y - 3, x + 1, y + 3, PANEL);
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff12232b);
        g.fill(HUB - 5, Y - 30, HUB + 5, Y + 30, RIM);
        g.fill(HUB - 4, Y - 30, HUB + 4, Y + 30, INK);
        for (int y : OUTLET) {
            lane(g, y == Y ? 31 : HUB - 4, X, y);
            socket(g, 184, y);
        }
        socket(g, 20, Y);
        socket(g, HUB, Y);
        socket(g, 50, 36);
        g.fill(48, 47, 52, 53, COPPER);
        g.fill(50, 51, 65, 53, GOLD);
        for (int i = 0; i < 4; i++) g.fill(62 + i, 49 + i, 63 + i, 51 + i, GOLD);
    }

    private static void coal(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 4, y - 2, x + 4, y + 2, 0xff071017);
        g.fill(x - 2, y - 4, x + 3, y + 3, 0xff071017);
        g.fill(x - 3, y - 2, x - 1, y + 1, SILVER);
        g.fill(x - 2, y - 3, x + 2, y - 1, 0xff73858c);
        g.fill(x + 1, y, x + 3, y + 2, COPPER);
        g.fill(x - 2, y + 3, x + 3, y + 4, GOLD);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        for (int i = 0; i < 3; ++i) { placed[i] = start(i); moving[i] = 0; }
        float beat = CLOCK * frame.phase();
        for (int n = 0; n < BATCH; ++n) {
            float t = beat - n;
            if (t < 0) break;
            int leg = itinerary[n], y = OUTLET[leg];
            if (t < 1) coal(g, 32 + Math.round(32 * t), Y);
            else if (t >= TRAVEL) ++placed[leg];
            else {
                ++moving[leg];
                if (leg == 0) coal(g, 87 + Math.round(17 * (t - 1)), Y);
                else if (t < 2) coal(g, HUB, Y + (leg == 1 ? -1 : 1) * (12 + Math.round(18 * (t - 1))));
                else coal(g, HUB + Math.round(46 * (t - 2)), y);
            }
        }
        for (int i = 0; i < 3; ++i) {
            int y = OUTLET[i], stock = placed[i] + moving[i];
            boolean focus = adjusting() && i == drag;
            int edge = focus ? GOLD : moving[i] > 0 ? COPPER : RIM;
            g.fill(X - 3, y - 9, X + 46, y + 10, edge);
            g.fill(X - 2, y - 8, X + 45, y + 9, INK);
            for (int j = 0; j < BATCH; ++j) {
                int x = X + j * 5;
                int tint = j < start(i) ? SILVER : j < placed[i] ? MINT : j < stock ? GOLD : PANEL;
                g.fill(x, y - 4, x + 4, y + 5, tint);
                if (j < stock) g.fill(x, y - 4, x + 4, y - 3, PAPER);
            }
            int mark = X + 5 * start(i);
            g.fill(mark - 1, y - 7, mark + 1, y - 5, GOLD);
            text(g, NUMBERS[stock], X + 38, y - 4, 13, stock == 0 ? GOLD : PAPER);
        }
        rail(g, 37, 112, 130, frame.phase(), MINT);
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int leg = bin(x, y);
        if (leg >= 0) {
            tip.add(say("read", start(leg), placed[leg], moving[leg]));
            tip.add(say("adjust"));
        } else if (inside(x, y, 62, 25, 60, 83)) tip.add(say("route"));
    }
}
