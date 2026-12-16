package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.PrismFlight;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;

/// A dispatch on a two-storey rack. Both mirrors ride one sliding frame.
/// Keep the receiver fixed: moving the frame changes the bends and their
/// times, but not the price unless the new line meets the roof support.
final class PrismPlate extends ProcessPlate {
    private static final int SOURCE = 26, BASE = 73, STEP = 15, EAST = 10, UP = 3;
    private static final int TOP = BASE - STEP * UP, TARGET = SOURCE + STEP * EAST;
    private static final int TRUSS = SOURCE + STEP * 7, WINDOW = 51;
    private static final int FIRST = 2, LAST = 8;
    private static final int LILAC = 0xFFDAB9FF, GLAZE = 0xFF835DB5, BED = 0xFF463564;
    private static final Identifier PARTS = texture("prism_parts");
    private static final String[] FIT = {"post", "mirror", "bay", "cell", "glass"};
    private static final int[] COUNTS = {1, 4, PrismFlight.BATCH, 12, 24, 64};
    private static final Component[] LABELS = IntStream.of(COUNTS)
            .mapToObj(n -> Component.literal("×" + n)).toArray(Component[]::new);
    private static final int RIGHT = Direction.EAST.get3DDataValue(), RISE = Direction.UP.get3DDataValue();
    private static final PrismFlight SHORT = PrismFlight.EMPTY.extend(RIGHT, EAST);
    private static final PrismFlight[] TALL = IntStream.rangeClosed(FIRST, LAST)
            .mapToObj(i -> PrismFlight.EMPTY.extend(RIGHT, i).extend(RISE, UP).extend(RIGHT, EAST - i))
            .toArray(PrismFlight[]::new);
    private static final Component[] TIMES = {duration(TALL[0]), duration(SHORT)};
    private static final Component[][] CHARGES = {prices(TALL[0]), prices(SHORT)};
    private static final Component STOP = text("prism.stop"), ZERO = Component.literal(EngineeringUnits.energy(0));

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "courier", "prism.title", List.of(),
                List.of(stack(Port.LEFT, MOON_POST_ITEM.get(), 2), stack(Port.TOP, PRISM_MIRROR_ITEM.get(), 2),
                        new Stack(Port.BOTTOM, List.of(WORKS_CRATE_ITEM.get(), Items.BARREL, PALLET_RACK_ITEM.get()), 2),
                        stack(Port.REAR, CHARGED_MOON_CELL.get(), 1), stack(Port.FRONT, Items.GLASS, 1)),
                List.of(), new ProcessStats(ProcessStats.Power.NONE, 0, TALL[0].ticks(), SHORT.ticks()),
                text("prism.lesson"), text("prism.replay"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < FIT.length; i++) {
            builder.addSlot(CRAFTING_STATION, 4 + i * 20, 97).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("prism.fit." + FIT[i])));
        }
    }

    PrismPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("prism.rise"), text("prism.flat")), new Track(108, 113, 90));
    }

    private static Component duration(PrismFlight route) {
        return Component.literal(EngineeringUnits.duration(Electrical.seconds(route.ticks())));
    }

    private static Component[] prices(PrismFlight route) {
        return IntStream.of(COUNTS).mapToObj(n -> Component.literal(EngineeringUnits.energy(route.joules(n))))
                .toArray(Component[]::new);
    }

    private int bend() { return preview().setting(0, 4); }
    private int lot() { return preview().setting(1, 2); }
    private boolean tinted() { return preview().setting(2, 0) == 1; }
    private int pivot() { return SOURCE + STEP * bend(); }
    private boolean obstructed() { return !upgraded() && pivot() >= TRUSS; }
    private int targetY() { return upgraded() ? BASE : TOP; }
    private PrismFlight route() { return upgraded() ? SHORT : TALL[bend() - FIRST]; }
    private void latch() { preview().load(obstructed() || tinted() ? 0 : 100, now()); }

    @Override void selectUpgrade(boolean flat) {
        super.selectUpgrade(flat);
        latch();
    }

    @Override int keyAt(double x, double y) {
        if (x >= 8 && x < 43 && y >= 20 && y < 39) return 0;
        int dx = upgraded() ? 101 : pivot(), dy = upgraded() ? BASE : WINDOW;
        if (Math.abs(x - dx) <= (upgraded() ? 8 : 11) && Math.abs(y - dy) <= (upgraded() ? 12 : 7)) return 1;
        return -1;
    }

    @Override void pressKey(int key) {
        if (key == 0) preview().settingAt(1, (lot() + 1) % COUNTS.length);
        if (key == 1) preview().settingAt(2, tinted() ? 0 : 1);
        latch();
    }

    @Override boolean regulator(double x, double y) {
        return !upgraded() && x >= SOURCE + STEP * FIRST - 9 && x <= SOURCE + STEP * LAST + 9
                && (y >= 79 && y < 91 || Math.abs(x - pivot()) <= 10 && y >= 20 && y <= 80 && keyAt(x, y) == -1);
    }

    @Override void adjust(double x, double y) {
        int next = Math.clamp((int) Math.round((x - SOURCE) / STEP), FIRST, LAST);
        if (next != bend()) {
            preview().settingAt(0, next);
            latch();
        }
    }

    @Override Component stage(double phase) {
        if (obstructed()) return text("prism.pillar");
        if (tinted()) return text("prism.shut");
        float distance = route().distanceAt((float) (route().ticks() * phase));
        if (distance == 0) return text("prism.launch");
        if (distance == route().distance()) return text("prism.dock");
        if (!upgraded() && (distance == bend() || distance == bend() + UP)) return text("prism.turn");
        return text("prism.pass");
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        int i = upgraded() ? 1 : 0;
        int y = targetY();
        boolean lotPacked = COUNTS[lot()] > PrismFlight.BATCH;
        ProcessArt.text(g, LABELS[lot()], 25, 25, 21, overKey(0) ? GOLD : lotPacked ? LILAC : PAPER);
        part(g, 19, 46, 0, 22, 13, 11);
        part(g, 15, 57, 61, 35, 23, 5);
        part(g, 15, 81, 61, 35, 23, 5);
        if (!upgraded()) {
            part(g, TARGET - 11, TOP + 9, 18, 18, 22, 45);
            part(g, TRUSS - 7, 46, 42, 20, 15, 38);
            rail(g);
        }
        part(g, TARGET - 11, 81, 61, 35, 23, 5);
        // Only actual clear spans receive a pilot. A failed test never
        // subtracts a theoretical cost or drifts a parcel through the wall.
        if (upgraded()) {
            beam(g, SOURCE, BASE, tinted() ? 96 : TARGET, BASE);
            part(g, 96, BASE - 8, 90 + (tinted() ? 16 : 0), 32, 11, 17);
            if (overKey(1)) g.fill(95, BASE + 9, 108, BASE + 10, GOLD);
        } else {
            int x = pivot();
            beam(g, SOURCE, BASE, obstructed() ? TRUSS - 8 : x, BASE);
            if (!obstructed()) {
                beam(g, x, BASE, x, tinted() ? WINDOW + 6 : TOP);
                if (!tinted()) beam(g, x, TOP, TARGET, TOP);
            }
            part(g, x - 7, TOP - 7, 64, 0, 15, 15);
            part(g, x - 7, BASE - 7, 48, 0, 15, 15);
            part(g, x - 8, WINDOW - 5, tinted() ? 100 : 80, 0, 17, 11);
            if (overKey(1)) g.fill(x - 9, WINDOW + 6, x + 10, WINDOW + 7, GOLD);
            if (obstructed()) {
                g.fill(TRUSS - 10, BASE - 3, TRUSS - 8, BASE + 4, RED);
                g.fill(TRUSS - 13, BASE, TRUSS - 10, BASE + 1, GOLD);
            }
        }
        part(g, SOURCE - 9, BASE - 9, 0, 0, 19, 18);
        part(g, TARGET - 9, y - 9, 24, 0, 19, 18);
        if (stalled()) {
            g.fill(SOURCE - 2, BASE - 1, SOURCE + 3, BASE + 2, RED);
            part(g, SOURCE - 5, 37, lotPacked ? 76 : 62, 20, 11, 11);
        } else packet(g, frame.phase(), lotPacked);
        ProcessArt.text(g, stalled() ? ZERO : CHARGES[i][lot()], 129, 96, 44, stalled() ? SILVER : GOLD);
        ProcessArt.text(g, stalled() ? STOP : TIMES[i], 177, 96, 42, stalled() ? RED : MINT);
        if (!stalled()) {
            int needle = 108 + Math.round(90 * frame.phase());
            g.fill(108, 113, needle + 1, 114, GLAZE);
            g.fill(needle, 110, needle + 1, 117, LILAC);
            part(g, needle - 3, 106, 106, 20, 7, 6);
        }
    }

    private void rail(GuiGraphicsExtractor g) {
        int first = SOURCE + STEP * FIRST, last = SOURCE + STEP * LAST;
        g.fill(first - 2, 84, last + 3, 88, INK);
        g.fill(first, 85, last + 1, 86, SILVER);
        for (int x = first; x <= last; x += STEP) g.fill(x, 84, x + 1, 88, x >= TRUSS ? RED : PAPER);
        if (adjusting()) g.fill(first, 88, last + 1, 89, MINT);
        part(g, pivot() - 4, 81, 94, 20, 9, 6);
    }

    private void packet(GuiGraphicsExtractor g, float phase, boolean packed) {
        var path = route();
        float distance = path.distanceAt(phase * path.ticks());
        float lift = upgraded() ? 0 : Math.clamp(distance - bend(), 0, UP);
        int x = SOURCE + Math.round((distance - lift) * STEP), y = BASE - Math.round(lift * STEP);
        g.fill(x - 5, y - 1, x + 6, y + 2, GLAZE);
        g.fill(x - 1, y - 5, x + 2, y + 6, GLAZE);
        part(g, x - 5, y - 5, packed ? 76 : 62, 20, 11, 11);
    }

    private void beam(GuiGraphicsExtractor g, int from, int y, int to, int top) {
        g.fill(from - 1, top - 1, to + 2, y + 2, BED);
        g.fill(from, top, to + 1, y + 1, stalled() ? GOLD : LILAC);
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 128, 64);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean flat, Ratings ignored) {
        var leg = flat ? SHORT : TALL[0];
        tip.add(text(flat ? "prism.flat_hint" : "prism.rise_hint"));
        bill(tip, leg);
    }

    private void bill(ITooltipBuilder tip, PrismFlight flight) {
        tip.add(text("prism.bill", flight.distance(), flight.turns(), COUNTS[lot()],
                EngineeringUnits.energy(flight.joules(COUNTS[lot()])), EngineeringUnits.duration(Electrical.seconds(flight.ticks()))));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (key == 0) {
            tip.add(text("prism.next", COUNTS[lot()], COUNTS[(lot() + 1) % COUNTS.length]));
            tip.add(text("prism.bundle"));
        } else if (key == 1) {
            tip.add(text(tinted() ? "prism.clear" : "prism.tint"));
            tip.add(text("prism.pause"));
        } else if (regulator(x, y) || obstructed()) {
            tip.add(obstructed() ? text("prism.adjust") : text("prism.drag", bend(), EAST - bend()));
            tip.add(text("prism.fit.mirror"));
        } else if (y >= 91 && x < 105) return;
        else if (x <= 45 && y <= 90) {
            tip.add(text("prism.fit.post"));
            tip.add(text("prism.fit.cell"));
        } else if (x >= 159 && y <= 90) {
            tip.add(text("prism.fit.bay"));
            tip.add(text("prism.pause"));
        } else {
            bill(tip, route());
            tip.add(text("prism.tariff"));
            tip.add(text("prism.timing"));
        }
    }
}
