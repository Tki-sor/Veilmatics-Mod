package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.MINT;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.RED;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.server.LineSemaphoreBlock;
import io.github.tki_sor.veilmatics.server.LineSemaphoreBlock.Flag;
import io.github.tki_sor.veilmatics.server.LineSemaphoreBlock.Watch;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.RouteFlagBlock;
import io.github.tki_sor.veilmatics.simulation.GalleryTrial;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.SightLane;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import static io.github.tki_sor.veilmatics.simulation.GalleryTrial.*;

/// A model of a real fault walk. The path has thirteen service bays and
/// three side sockets. Closing an inlet is not yet a low-water trip; the
/// water and outlet room already present drive the last complete strokes.
final class GalleryPlate extends ProcessPlate {
    private static final int FILTER = 10, NEXT = 11, LEFT = 12, RIGHT = 13;
    private static final int[] XC = {101 - 11 * WEST, 101 + 11 * NEAR, 101 + 11 * FAR};
    private static final int AQUA = 0xff53dbeb, STEEL = 0xff47656d, INK = 0xff101c22, PALE = 0xffffe4ae;
    private static final int[] TINT = {AQUA, 0xffed6848, GOLD};
    private static final int[] FAULTS = {ProcessBuffer.DRY, ProcessBuffer.JAMMED, ProcessBuffer.UNPOWERED};
    private static final String[] SOCKETS = {"flag", "mast", "deck", "cell"};
    private static final Watch[] WATCHES = {Watch.FAULT, Watch.FLUID, Watch.OUTPUT, Watch.POWER, Watch.WORK};
    private static final Component[] LABELS = new Component[WATCHES.length];
    private static final Component[] DISTANCES = new Component[SightLane.RANGE + 1];
    private static final Component[] FILL = new Component[MAX_DOSES + 1];
    private static final Component[] FREE = new Component[MAX_ROOM + 1];
    private static final Component[] FALLS = {text("walk.dry"), text("walk.jam"), text("walk.dark")};
    private static final Component PRIME = text("walk.prime"), LOAD = text("walk.load"), WORK = text("walk.work");
    private static final Component START = text("walk.start"), FIXED = text("walk.fixed"), NEXT_CHANGE = text("walk.next");
    private static final Component RUN = Component.literal(EngineeringUnits.power(Electrical.workshopWatts(false)));
    private static final Component OFF = Component.literal(EngineeringUnits.power(0));
    static {
        for (int i = 0; i < WATCHES.length; i++) LABELS[i] = text("walk.watch." + WATCHES[i].getSerializedName());
        DISTANCES[0] = Component.literal("··");
        for (int i = 1; i < DISTANCES.length; i++) DISTANCES[i] = Component.literal((i < 10 ? "0" : "") + i);
        for (int i = 0; i < FILL.length; i++) FILL[i] = Component.literal(EngineeringUnits.volume(i * ProcessWater.ELECTROLYSIS_MB));
        for (int i = 0; i < FREE.length; i++) FREE[i] = text("walk.free", i);
    }
    private static final Scrubber TRACKS = new Scrubber() {
        @Override public boolean contains(double x, double y) { return x >= 24 && x <= 201 && y >= 95 && y < 121; }
        @Override public double fraction(double x, double y) { return Math.clamp((x - 33) / 165, 0, 1); }
    };
    private final SightLane west = new SightLane(), east = new SightLane();
    private final Flag[] lamps = new Flag[3];
    private SightLane.Face left = SightLane.Face.EMPTY, right = SightLane.Face.EMPTY;
    private GalleryTrial film;
    private int watch;

    GalleryPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("walk.trip"), text("walk.bypass")), TRACKS);
    }

    static MachineRecipe lesson() {
        return card(Machine.INTERLOCK, "gallery", "walk.title", List.of(), List.of(
                stack(Port.FRONT, ContentRegistry.ROUTE_FLAG_ITEM.get(), 1),
                stack(Port.LEFT, ContentRegistry.LINE_SEMAPHORE_ITEM.get(), 3),
                new MachineRecipe.Stack(Port.BOTTOM, List.of(ContentRegistry.SERVICE_DECK_ITEM.get(),
                        ContentRegistry.GUARD_RAIL_ITEM.get()), WEST + FAR + 1),
                stack(Port.RIGHT, ContentRegistry.ELECTROLYSIS_CELL_ITEM.get(), 3)),
                List.of(), ProcessStats.unpowered(TICKS), text("walk.scene"), text("walk.buffers"), text("walk.how"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < SOCKETS.length; i++) builder.addSlot(CRAFTING_STATION, 4, 25 + 24 * i)
                .addItemStacks(recipe.kept().get(i).displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(text("walk." + SOCKETS[i])));
    }

    private GalleryTrial reel() {
        int doses = preview().setting(WATER, 2);
        int free = preview().setting(TAIL, 1);
        boolean dark = preview().setting(POWER, 1) != 0;
        if (film == null || film.doses() != doses || film.room() != free || film.unpowered() != dark
                || film.clear() != upgraded()) film = new GalleryTrial(doses, free, dark, upgraded());
        return film;
    }

    private void sample(int t) {
        watch = Math.floorMod(preview().setting(3, 0), WATCHES.length);
        west.begin();
        east.begin();
        west.release();
        east.release();
        for (int i = WATER; i <= POWER; i++) {
            var flag = LineSemaphoreBlock.report(film.stopped(i, t) ? FAULTS[i] : ProcessBuffer.RUNNING,
                    i == TAIL ? MachinePorts.Role.BYPRODUCT : null);
            lamps[i] = flag;
            var lane = i == WATER ? west : east;
            lane.observe(bay(i), i == WATER ? SightLane.STARBOARD : SightLane.PORT,
                    flag.signal(), WATCHES[watch].accepts(flag));
        }
        // Keep a manual look anchored to a concrete socket, not to a list index.
        int saved = preview().setting(4, 0);
        if (saved > 0) {
            int since = saved >>> 3;
            if ((saved & 1) != 0) west.look(WEST, SightLane.STARBOARD, since);
            int second = saved >>> 1 & 3;
            if (second > 0) east.look(second == 1 ? NEAR : FAR, SightLane.PORT, since);
        }
        left = west.face(t, false);
        right = east.face(t, false);
    }

    @Override int keyAt(double x, double y) {
        if (y < 21 || y >= 95 || x < 23 || x >= 202) return -1;
        if (y >= 69 && y < 81) return x < 101 ? LEFT : RIGHT;
        if (x >= 68 && x < 120) {
            if (y < 35) return FILTER;
            if (y >= 81) return NEXT;
            return x < 101 ? LEFT : RIGHT;
        }
        return x < 68 ? WATER : x < 156 ? TAIL : POWER;
    }

    @Override void pressKey(int key) {
        var trial = reel();
        int tick = trial.tick(preview().frame(now()).phase());
        sample(tick);
        if (key == NEXT) {
            if (trial.clear()) selectUpgrade(false);
            int edge = reel().next(tick);
            preview().seek((edge + .25) / TICKS, now());
            return;
        }
        if (key == LEFT || key == RIGHT) {
            SightLane lane = key == LEFT ? west : east;
            var focus = lane.face(tick, true);
            if (!focus.raised()) {
                // With no live match, find the next matching stroke without
                // creating an alarm that the story's equipment cannot raise.
                for (int j = 1; j <= TICKS / PERIOD; ++j) {
                    int t = (tick / PERIOD + j) * PERIOD % TICKS;
                    sample(t);
                    if (!(key == LEFT ? left : right).raised()) continue;
                    preview().seek((t + .25) / TICKS, now());
                    focus = lane.face(t, true);
                    tick = t;
                    break;
                }
                if (!focus.raised()) return;
            }
            int eyes = key == LEFT ? 1 : focus.blocks() == NEAR ? 2 : 4;
            preview().settingAt(4, tick << 3 | eyes);
            return;
        }
        preview().settingAt(4, 0);
        if (key == FILTER) preview().settingAt(3, (watch + 1) % WATCHES.length);
        else {
            selectUpgrade(false);
            if (key == WATER) preview().settingAt(key, trial.doses() % MAX_DOSES + 1);
            if (key == TAIL) preview().settingAt(key, (trial.room() + 1) % (MAX_ROOM + 1));
            if (key == POWER) preview().settingAt(key, trial.unpowered() ? 0 : 1);
        }
    }

    private Component caption(int i, int tick) {
        if (film.stopped(i, tick)) return FALLS[i];
        if (film.isolated(i, tick)) return i == WATER ? PRIME : LOAD;
        return WORK;
    }

    @Override Component stage(double phase) {
        var trial = reel();
        int tick = trial.tick(phase);
        for (int i = WATER; i <= POWER; ++i) if (trial.stopped(i, tick)) return FALLS[i];
        for (int i = WATER; i <= POWER; ++i) if (trial.isolated(i, tick)) return caption(i, tick);
        return !trial.clear() && tick >= trial.reset(TAIL) ? FIXED : START;
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var trial = reel();
        int tick = trial.tick(frame.phase());
        sample(tick);
        for (int i = WATER; i <= POWER; ++i) bath(g, i, tick);
        ProcessArt.text(g, LABELS[watch], 94, 24, 41, overKey(FILTER) ? PAPER : GOLD);
        ProcessArt.text(g, NEXT_CHANGE, 94, 83, 39, overKey(NEXT) ? PAPER : SILVER);
        wing(g, left, -1, overKey(LEFT));
        wing(g, right, 1, overKey(RIGHT));
        // Analog readback on the front of the post.
        int n = left.matches() + right.matches();
        for (int i = 0; i < 3; i++) g.fill(98 + i * 2, 53, 99 + i * 2, 56, i < n ? GOLD : INK);
        int current = x(tick);
        g.fill(current, 96, current + 1, 118, PAPER);
        g.fill(current - 1, 96, current + 2, 98, PAPER);
    }

    private static int x(int tick) { return 33 + 165 * tick / TICKS; }

    private void bath(GuiGraphicsExtractor g, int i, int tick) {
        int x = XC[i];
        boolean cut = film.isolated(i, tick), stopped = film.stopped(i, tick);
        int room = film.reserve(i, tick);
        int hue = stopped ? TINT[i] : cut ? GOLD : MINT;
        Component amount = i == WATER ? FILL[room] : i == TAIL ? FREE[room] : cut ? OFF : RUN;
        ProcessArt.text(g, amount, x, 24, 32, overKey(i) ? PAPER : hue);
        if (overKey(i)) {
            g.fill(x - 15, 33, x + 16, 34, PAPER);
            g.fill(x - 11, 92, x + 12, 93, PAPER);
        }
        // Each blue line is a full working dose, not the capacity of the entire cell.
        g.fill(x - 10, 48, x + 11, 54, INK);
        if (i == WATER) {
            if (room > 0) {
                g.fill(x - 10, 54 - room, x + 11, 54, 0xff246c86);
                g.fill(x - 10, 54 - room, x + 11, 55 - room, AQUA);
            }
        } else {
            g.fill(x - 10, 50, x + 11, 54, 0xff205261);
            if (i == TAIL) {
                for (int j = 0; j < MAX_ROOM; ++j) {
                    int p = x - 8 + j * 6;
                    g.fill(p, 49, p + 5, 54, INK);
                    if (j < MAX_ROOM - room) {
                        g.fill(p + 1, 50, p + 4, 53, 0xffbe6c42);
                        g.fill(p + 1, 50, p + 4, 51, PALE);
                    }
                }
            } else {
                g.fill(x - 9, 51, x - 3, 53, GOLD);
                g.fill(x + 3, 51, x + 9, 53, cut ? STEEL : GOLD);
                if (!cut) g.fill(x - 3, 51, x + 3, 53, PALE);
                else for (int j = 0; j < 4; j++) g.fill(x - 4 + j, 50 - j, x - 2 + j, 52 - j, GOLD);
            }
        }
        if (!stopped) {
            int step = (tick % PERIOD) / 6;
            g.fill(x - 3, 45 + step % 2, x + 4, 47 + step % 2, 0xff5aaaae);
            g.fill(x - 2 + step % 5, 44, x - 1 + step % 5, 45, PAPER);
            g.fill(x - 8, 56, x - 7 + 16 * (tick % PERIOD) / PERIOD, 57, MINT);
        } else g.fill(x - 3, 45, x + 4, 46, STEEL);
        g.fill(x - 2, 62, x + 3, 65, cut && !stopped ? MINT : hue);
        g.fill(x - 1, 62, x + 1, 63, PAPER);
        ProcessArt.text(g, caption(i, tick), x, 83, 34, stopped ? hue : cut ? GOLD : SILVER);
        int y = 98 + 7 * i;
        int trip = x(film.trip(i)), reset = x(film.reset(i));
        if (film.cut(i) < TICKS) {
            int start = x(film.cut(i));
            if (start < trip) g.fill(start, y + 2, trip, y + 4, GOLD);
            g.fill(start, y, start + 1, y + 5, PAPER);
            g.fill(trip, y, reset, y + 4, TINT[i]);
        }
        for (int t = 0; t < TICKS && t < tick; t += PERIOD) {
            if (!film.stopped(i, t) && tick >= t + PERIOD)
                g.fill(x(t + PERIOD) - 2, y + 1, x(t + PERIOD), y + 4, MINT);
        }
    }

    private static void wing(GuiGraphicsExtractor g, SightLane.Face face, int sign, boolean hover) {
        boolean live = face.raised();
        int hue = !live ? STEEL : switch (RouteFlagBlock.cause(face)) {
            case DRY -> AQUA;
            case TAIL -> TINT[TAIL];
            case DRIVE -> GOLD;
            default -> MINT;
        };
        int base = 101 + sign * 5;
        for (int j = 1; j < 11; j++) {
            int x = base + sign * j, y = 43 + (live ? 0 : j);
            g.fill(x, y, x + 1, y + 3, hover ? PAPER : SILVER);
            g.fill(x, y + 2, x + 1, y + 3, STEEL);
        }
        int x = base + sign * 10, y = live ? 44 : 54;
        g.fill(x - 3, y - 4, x + 4, y + 3, INK);
        g.fill(x - 2, y - 3, x + 3, y + 2, hue);
        if (live) {
            for (int j = 1; j < face.matches(); j++) g.fill(x - 2, y - 6 - j, x + 3, y - 5 - j, GOLD);
            switch (RouteFlagBlock.cause(face)) {
                case DRY -> g.fill(x - 1, y + 2, x + 2, y + 4, AQUA);
                case TAIL -> g.fill(x, y - 4, x + 1, y + 3, INK);
                case DRIVE -> g.fill(x, y - 4, x + 1, y, INK);
                default -> g.fill(x, y - 4, x + 1, y + 3, PAPER);
            }
            for (int b = 2; b <= face.blocks(); ++b) {
                int bx = 101 + sign * 11 * b;
                g.fill(bx - 2, 73, bx + 3, 75, face.held() || hover ? PAPER : hue);
                if (b == face.blocks()) {
                    g.fill(bx, 68, bx + 1, 74, hue);
                    g.fill(bx - 5, 59, bx - 3, 63, hue);
                    g.fill(bx + 4, 59, bx + 6, 63, hue);
                }
            }
        }
        ProcessArt.text(g, DISTANCES[face.blocks()], 101 + sign * 9, 64, 13, hover ? PAPER : live ? hue : STEEL);
    }

    private static String time(int ticks) { return EngineeringUnits.duration(Electrical.seconds(ticks)); }

    @Override void describeMode(ITooltipBuilder tip, boolean clear, Ratings readings) {
        tip.add(text(clear ? "walk.steady" : "walk.plan"));
        tip.add(text("walk.scene"));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        int tick = reel().tick(phase);
        for (int i = WATER; i <= POWER; i++)
            tip.add(text("walk.entry", text("walk.point." + i), caption(i, tick), film.produced(i, tick)));
        tip.add(text("walk.trace"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        int tick = reel().tick(preview().frame(now()).phase());
        sample(tick);
        if (key == LEFT || key == RIGHT) {
            var side = key == LEFT ? left : right;
            if (side.raised()) tip.add(text("walk.target", side.blocks(), RouteFlagBlock.cause(side).label()));
            tip.add(text("walk.count", side.matches(), side.posts(), LABELS[watch]));
            tip.add(text("walk.how"));
        } else if (key == FILTER) {
            tip.add(text("walk.selector", LABELS[watch]));
            tip.add(text("walk.compare", left.matches() + right.matches()));
        } else if (key == NEXT) {
            tip.add(text("walk.jump"));
        } else if (key >= WATER && key <= POWER) {
            tip.add(text("walk.entry", text("walk.point." + key), lamps[key].label(), film.produced(key, tick)));
            tip.add(text("walk.change." + key, key == WATER ? FILL[film.doses()] : key == TAIL ? FREE[film.room()]
                    : text(film.unpowered() ? "walk.dark" : "walk.work")));
            if (film.trip(key) < TICKS) tip.add(text("walk.window", time(film.cut(key)), time(film.trip(key)), time(film.reset(key))));
            else tip.add(text("walk.steady"));
        }
    }
}
