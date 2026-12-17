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

/// Both layouts use the same live priority as the machine. Drag a bunker
/// to set its starting reserve; amber blocks count fuel already in flight.
final class StokerPlate extends ProcessPlate {
    private static final int RIM = 0xff496773, PANEL = 0xff1b3440, COPPER = 0xff99623e;
    private static final int HUB = 75, TRUNK = 61, CHILD = 94, Y = 66, X = 126;
    private static final int RETURN = 4, MAX = 6;

    private record Bay(int y, int seed) {}
    private static final Bay[] SINGLE = {new Bay(Y, 0), new Bay(36, 4), new Bay(96, 2)};
    private static final Bay[] TWIN = {new Bay(54, 0), new Bay(31, 4), new Bay(78, 1), new Bay(101, 2)};
    private static final Component[] NUMBERS = new Component[17];

    static {
        for (int i = 0; i < NUMBERS.length; ++i) NUMBERS[i] = Component.literal(Integer.toString(i));
    }

    static MachineRecipe lesson(boolean twin) {
        var pieces = twin ? List.of(stack(Port.TOP, FUEL_BALANCER_ITEM.get(), 1),
                        stack(Port.BOTTOM, SPLITTER_ITEM.get(), 1), stack(Port.FRONT, STEAM_GENERATOR_ITEM.get(), 1),
                        stack(Port.LEFT, CHARCOAL_KILN_ITEM.get(), 1))
                : List.of(stack(Port.TOP, FUEL_BALANCER_ITEM.get(), 1), stack(Port.BOTTOM, SPLITTER_ITEM.get(), 1),
                        stack(Port.FRONT, STEAM_GENERATOR_ITEM.get(), 1));
        return MachineRecipes.card(Machine.CARBONIZATION, twin ? "trunk" : "stoker", twin ? "stoker.tree" : "stoker.title",
                List.of(new Stack(Port.REAR, List.of(Items.CHARCOAL, Items.COAL), twin ? 10 : 6)),
                pieces, List.of(), ProcessStats.unpowered((twin ? 14 : 9) * BeltTransfer.STANDARD_TICKS),
                say("mount"), say(twin ? "reserve" : "route"));
    }

    private static Component say(String name, Object... args) { return MachineRecipe.text("stoker." + name, args); }
    private static boolean paired(MachineRecipe card) { return card.kept().size() == 4; }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe card, long bucket) {
        boolean twin = paired(card);
        ProcessIndicators.stack(b, INPUT, card.inputs().getFirst(), 12, Y - 8, say("route"));
        retained(b, card.kept().getFirst(), twin ? 37 : 42, twin ? 88 : 28, say("mount"));
        retained(b, card.kept().get(1), (twin ? TRUNK : HUB) - 8, Y - 8, say("split"));
        for (var bay : twin ? TWIN : SINGLE) retained(b, card.kept().get(2), 176, bay.y - 8, say("reserve"));
        if (twin) {
            retained(b, card.kept().get(3), 12, 28, say("pilot"));
            for (int y : new int[]{43, 89}) retained(b, card.kept().getFirst(), CHILD - 8, y - 8, say("relay"));
        }
    }

    private final boolean twin;
    private final Bay[] bays;
    private final int[] itinerary;
    private final int[] placed = new int[4], moving = new int[4];
    private final int clock;
    private int drag = -1, plan = -1;

    StokerPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(37, 112, 130));
        twin = paired(recipe);
        bays = twin ? TWIN : SINGLE;
        itinerary = new int[twin ? 10 : 6];
        clock = itinerary.length + (twin ? 4 : 3);
        route();
    }

    private int start(int port) { return preview().setting(port, bays[port].seed); }
    private boolean lit() { return preview().setting(RETURN, 0) == 1; }

    private void route() {
        // JEI restores the scrubber and all five settings after constructing
        // the plate. Never keep a route planned for an earlier history entry.
        int code = lit() ? 1 : 0;
        for (int i = 0; i < bays.length; i++) code = code * 8 + start(i);
        if (code == plan) return;
        plan = code;
        int[] left = { start(0), start(1), twin ? FuelPriority.CLOSED : start(2) };
        int cursor = 0;
        if (!twin) {
            for (int i = 0; i < itinerary.length; ++i) {
                int leg = itinerary[i] = FuelPriority.choose(left, cursor);
                ++left[leg];
                cursor = (leg + 1) % 3;
            }
            return;
        }
        int[] right = { start(2), FuelPriority.CLOSED, start(3) };
        int[] trunk = { 0, lit() ? FuelPriority.CLOSED : FuelPriority.KINDLING, 0 };
        int west = 0, east = 0;
        for (int i = 0; i < itinerary.length; ++i) {
            trunk[0] = FuelPriority.afterQueue(left, 0, 1);
            trunk[2] = FuelPriority.afterQueue(right, 0, 1);
            int branch = FuelPriority.choose(trunk, cursor);
            cursor = (branch + 1) % 3;
            if (branch == 1) {
                itinerary[i] = RETURN;
                trunk[1] = FuelPriority.CLOSED;
            } else if (branch == 0) {
                int port = FuelPriority.choose(left, west);
                ++left[port];
                west = (port + 1) % 3;
                itinerary[i] = port;
            } else {
                int port = FuelPriority.choose(right, east);
                ++right[port];
                east = (port + 1) % 3;
                itinerary[i] = port == 0 ? 2 : 3;
            }
        }
    }

    private int bin(double x, double y) {
        for (int i = 0; i < bays.length; i++) if (inside(x, y, X - 3, bays[i].y - 10, 48, 21)) return i;
        return -1;
    }

    @Override boolean regulator(double x, double y) { return bin(x, y) >= 0; }
    @Override void beginAdjust(double x, double y) { drag = bin(x, y); adjust(x, y); }
    @Override void adjust(double x, double y) {
        if (drag < 0) return;
        int n = (int) Math.round(Math.clamp((x - X) / 30, 0, 1) * MAX);
        if (n == start(drag)) return;
        preview().settingAt(drag, n);
        review();
    }

    @Override int keyAt(double x, double y) {
        if (twin && inside(x, y, 33, 28, 16, 16)) return RETURN;
        return inside(x, y, 10, 89, 19, 16) ? 1 : -1;
    }

    @Override void pressKey(int key) {
        if (key == RETURN) {
            preview().settingAt(RETURN, lit() ? 0 : 1);
            review();
        } else MachineBook.open(Machine.CARBONIZATION.recipeId(twin ? "stoker" : "trunk"));
    }

    private void review() {
        route();
        if (!preview().paused()) {
            long now = now();
            preview().seek(0, now);
            preview().togglePause(now);
        }
    }

    @Override Component stage(double phase) {
        return say("progress", Math.clamp((int) (clock * phase), 0, itinerary.length), itinerary.length);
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

    private static void riser(GuiGraphicsExtractor g, int x, int from, int to) {
        g.fill(x - 5, from, x + 5, to, RIM);
        g.fill(x - 4, from, x + 4, to, INK);
        for (int y = from + 2; y < to - 1; y += 5) g.fill(x - 3, y, x + 3, y + 1, PANEL);
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        boolean twin = paired(recipe);
        g.fill(0, 19, 204, 122, 0xff12232b);
        if (twin) {
            riser(g, TRUNK, 36, Y);
            lane(g, 31, TRUNK + 4, 36);
            lane(g, 31, 81, Y);
            riser(g, 80, 43, 89);
            for (int y : new int[]{43, 89}) {
                lane(g, 76, 114, y);
                riser(g, 113, y - 12, y + 12);
                socket(g, CHILD, y);
            }
            socket(g, 20, 36);
        } else riser(g, HUB, 36, 96);
        for (var bay : twin ? TWIN : SINGLE) {
            lane(g, twin ? 109 : bay.y == Y ? 31 : HUB - 4, X, bay.y);
            socket(g, 184, bay.y);
        }
        socket(g, 20, Y);
        socket(g, twin ? TRUNK : HUB, Y);
        if (twin) {
            socket(g, 45, 96);
            g.fill(56, 94, 63, 98, COPPER);
            g.fill(60, 80, 62, 96, GOLD);
            for (int i = 0; i < 4; i++) g.fill(60 - i, 79 + i, 62 + i, 80 + i, GOLD);
        } else {
            socket(g, 50, 36);
            g.fill(48, 47, 52, 53, COPPER);
            g.fill(50, 51, 65, 53, GOLD);
            for (int i = 0; i < 4; i++) g.fill(62 + i, 49 + i, 63 + i, 51 + i, GOLD);
        }
    }

    private static void coal(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 4, y - 2, x + 4, y + 2, 0xff071017);
        g.fill(x - 2, y - 4, x + 3, y + 3, 0xff071017);
        g.fill(x - 3, y - 2, x - 1, y + 1, SILVER);
        g.fill(x - 2, y - 3, x + 2, y - 1, 0xff73858c);
        g.fill(x + 1, y, x + 3, y + 2, COPPER);
        g.fill(x - 2, y + 3, x + 3, y + 4, GOLD);
    }

    private void link(GuiGraphicsExtractor g) {
        int tint = overKey(1) ? GOLD : SILVER;
        g.fill(10, 89, 29, 105, overKey(1) ? COPPER : RIM);
        g.fill(11, 90, 28, 104, INK);
        g.fill(13, 96, 18, 98, tint);
        g.fill(16, 93, 18, 101, tint);
        for (int y = 93; y <= 100; y += 7) {
            g.fill(18, y, 24, y + 1, tint);
            if (twin) g.fill(23, y - 1, 26, y + 2, MINT);
            else {
                g.fill(22, y - 1, 23, y + 2, GOLD);
                g.fill(23, y - 2, 26, y - 1, GOLD);
                g.fill(23, y + 1, 26, y + 2, GOLD);
            }
        }
    }

    private void transit(GuiGraphicsExtractor g, int leg, float t) {
        int y = bays[leg].y;
        if (!twin) {
            if (leg == 0) coal(g, 87 + Math.round(17 * (t - 1)), Y);
            else if (t < 2) coal(g, HUB, Y + (leg == 1 ? -1 : 1) * (12 + Math.round(18 * (t - 1))));
            else coal(g, HUB + Math.round(46 * (t - 2)), y);
        } else {
            int row = leg < 2 ? 43 : 89;
            if (t < 2) coal(g, 80, Y + Math.round((row - Y) * (t - 1)));
            else if (t < 3) coal(g, 80 + Math.round(33 * (t - 2)), row);
            else coal(g, 113 + Math.round(8 * (t - 3)), row + Math.round((y - row) * (t - 3)));
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        route();
        link(g);
        for (int i = 0; i < bays.length; ++i) { placed[i] = start(i); moving[i] = 0; }
        float beat = clock * frame.phase();
        if (twin) {
            boolean ready = lit() || beat >= 3;
            g.fill(33, 28, 49, 44, overKey(RETURN) ? GOLD : ready ? COPPER : RIM);
            g.fill(34, 29, 48, 43, INK);
            if (ready) coal(g, 41, 36);
            else g.fill(37, 35, 45, 37, RIM);
        }
        for (int n = 0; n < itinerary.length; ++n) {
            float t = beat - n;
            if (t < 0) break;
            int leg = itinerary[n];
            if (t < 1) coal(g, 32 + Math.round((twin ? 18 : 32) * t), Y);
            else if (leg == RETURN) {
                if (t < 2) coal(g, TRUNK, 54 - Math.round(18 * (t - 1)));
                else if (t < 3) coal(g, TRUNK - Math.round(20 * (t - 2)), 36);
            } else if (t >= (twin ? 4 : 3)) ++placed[leg];
            else {
                ++moving[leg];
                transit(g, leg, t);
            }
        }
        for (int i = 0; i < bays.length; ++i) {
            int y = bays[i].y, stock = placed[i] + moving[i];
            boolean focus = adjusting() && i == drag;
            int edge = focus ? GOLD : moving[i] > 0 ? COPPER : RIM;
            g.fill(X - 3, y - 9, X + 46, y + 10, edge);
            g.fill(X - 2, y - 8, X + 45, y + 9, INK);
            for (int j = 0; j < (stock > MAX ? MAX * 2 : MAX); ++j) {
                int x = X + j % MAX * 5;
                int tint = j < start(i) ? SILVER : j < placed[i] ? MINT : j < stock ? GOLD : PANEL;
                int top = y + (stock > MAX && j < MAX ? 1 : -4);
                g.fill(x, top, x + 4, top + (stock > MAX ? 4 : 9), tint);
                if (j < stock) g.fill(x, top, x + 4, top + 1, PAPER);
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
        } else if (keyAt(x, y) == RETURN) tip.add(say(lit() ? "remove" : "prime"));
        else if (keyAt(x, y) == 1) tip.add(say(twin ? "single" : "paired"));
        else if (inside(x, y, 57, 25, 65, 83)) tip.add(say(twin ? "relay" : "route"));
    }
}
