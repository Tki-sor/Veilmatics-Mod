package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.WorkshopTrim.*;
import static io.github.tki_sor.veilmatics.server.PlantMilestone.*;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PlantMilestone;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// K's engineering board is available outside the guided camp as well. A press,
/// a pump or a shared ore line can be commissioned before the relevant page is read.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
final class PlantRoute extends Screen implements WorkshopSurface {
    private static final int INK = 0xff102129, RAIL = 0xff45616a;
    private static long records;

    @SubscribeEvent
    public static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(PlantMilestone.Snapshot.TYPE, (snapshot, context) -> records = snapshot.records());
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) { records = 0; }

    private record Job(PlantMilestone test, String id, ItemStack icon, ItemStack feed, ItemStack machine,
                       ItemStack product) {
        boolean done() { return test.done(records); }
        Component copy(String field) { return text(id + "." + field); }
    }

    private record Track(String name, List<Job> jobs) {}

    private static Job job(PlantMilestone test, Item icon, Item feed, Item machine, Item product) {
        return new Job(test, test.name().toLowerCase(Locale.ROOT), new ItemStack(icon),
                new ItemStack(feed), new ItemStack(machine), new ItemStack(product));
    }

    /// Each diagram traces one connection, not a substitute for the exact JEI recipe.
    private static List<Track> tracks() {
        var press = MECHANICAL_PRESS_ITEM.get();
        var pump = RIVER_PUMP_ITEM.get();
        var boiler = STEAM_GENERATOR_ITEM.get();
        var cell = ELECTROLYSIS_CELL_ITEM.get();
        var mine = POWERED_MINE_ITEM.get();
        var furnace = BLAST_FOUNDRY_ITEM.get();
        var steel = ALLOY_FURNACE_ITEM.get();
        var assembler = ARCANE_ASSEMBLER_ITEM.get();
        var jig = JIG_TABLE_ITEM.get();
        var belt = BELT_ITEM.get();
        var cable = POWER_CABLE_ITEM.get();
        var pipe = FLUID_PIPE_ITEM.get();
        var line = ROPEWAY_STATION_ITEM.get();
        var bearing = PRECISION_BEARING.get();
        var chamber = CRYSTAL_RETORT_ITEM.get();
        var circuit = CONTROL_CIRCUIT.get();
        var casing = MACHINE_CASING.get();
        var crusher = ORE_CRUSHER_ITEM.get();
        var sieve = RIFFLE_TABLE_ITEM.get();
        var turbine = EXHAUST_TURBINE_ITEM.get();
        var mergeGate = MERGE_GATE_ITEM.get();
        return List.of(
                new Track("power", List.of(
                        job(PRESSED, press, Items.IRON_INGOT, press, IRON_PLATE.get()),
                        job(WATER, pump, WATER_WHEEL_ITEM.get(), pump, pipe),
                        job(STEAM, boiler, Items.COAL, boiler, cable),
                        job(ETCHED, cell, Items.AMETHYST_SHARD, cell, ETCHED_CRYSTAL.get()))),
                new Track("metals", List.of(
                        job(MINE, mine, GEOLOGIC_SAMPLER.get(), mine, Items.RAW_IRON),
                        job(CRUSHED, crusher, Items.RAW_IRON, crusher, CRUSHED_IRON.get()),
                        job(WASHED, sieve, CRUSHED_IRON.get(), sieve, Items.IRON_NUGGET),
                        job(CAST, furnace, Items.RAW_IRON, furnace, Items.IRON_INGOT),
                        job(INGOT, assembler, Items.COPPER_NUGGET, assembler, Items.COPPER_INGOT))),
                new Track("parts", List.of(
                        job(STEEL, steel, IRON_PLATE.get(), steel, STEEL_PLATE.get()),
                        job(STEELWORKS, BLAST_STOVE_ITEM.get(), IRON_PLATE.get(), furnace, STEEL_PLATE.get()),
                        job(BELTS, belt, SHAFT_ITEM.get(), jig, belt),
                        job(CABLE, cable, Items.COPPER_INGOT, jig, cable),
                        job(PIPE, pipe, Items.GLASS, jig, pipe))),
                new Track("precision", List.of(
                        job(BEARING, bearing, COPPER_STRIP.get(), jig, bearing),
                        job(SILICA, chamber, Items.SAND, chamber, SILICA_PLATE.get()),
                        job(CIRCUIT, circuit, SILICA_PLATE.get(), jig, circuit),
                        job(CASING, casing, STEEL_PLATE.get(), jig, casing),
                        job(MACHINERY, jig, casing, jig, press))),
                new Track("distribution", List.of(
                        job(TURBINE, turbine, IMPULSE_TURBINE_ITEM.get(), turbine, cable),
                        job(MERGE, mergeGate, belt, mergeGate, belt),
                        job(FREIGHT, line, Items.BARREL, line, Items.CHEST),
                        job(SORTED, FREIGHT_HUB_ITEM.get(), FREIGHT_HUB_ITEM.get(), FREIGHT_GALLERY_ITEM.get(), FREIGHT_GATE_ITEM.get()),
                        job(REPLICATED, BLUEPRINT_BENCH_ITEM.get(), SITE_CASE.get(), BLUEPRINT_BENCH_ITEM.get(), press))));
    }

    private final List<Track> lines = tracks();
    private final FieldbookLeaf notes = new FieldbookLeaf();
    private final KeyMapping key;
    private final @Nullable Screen journal;
    private final boolean nested;
    private final int count;
    private int x, y, w, h, left, right, step, row, col;
    private Fieldbook.@Nullable Symbol hover;

    PlantRoute(KeyMapping key, @Nullable Screen journal, boolean nested) {
        super(text("title"));
        this.key = key;
        this.journal = journal;
        this.nested = nested;
        count = lines.stream().mapToInt(line -> line.jobs.size()).sum();
        next();
    }

    private static Component text(String path) { return Component.translatable("plant.veilmatics." + path); }
    Fieldbook.@Nullable Symbol symbol() { return hover; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.gui.setScreen(nested ? journal : null); }

    private void select(int r, int c) {
        row = Math.floorMod(r, lines.size());
        col = Math.floorMod(c, lines.get(row).jobs.size());
        notes.reset();
    }

    private void next() {
        for (int r = 0; r < lines.size(); r++) {
            var jobs = lines.get(r).jobs;
            for (int c = 0; c < jobs.size(); c++) {
                if (!jobs.get(c).done()) {
                    select(r, c);
                    return;
                }
            }
        }
    }

    @Override protected void init() {
        w = Math.min(442, width - 10);
        h = Math.min(248, height - 8);
        x = (width - w) / 2;
        y = (height - h) / 2;
        left = x + 7;
        right = x + w / 2 - 5;
        step = (h - 51) / lines.size();
        int footer = y + h - 23;
        for (int r = 0; r < lines.size(); r++) {
            var jobs = lines.get(r).jobs;
            int stride = (right - left - 17) / Math.max(4, jobs.size());
            int top = rowTop(r) + (step >= 35 ? 11 : 0);
            int middle = top + (step - (step >= 35 ? 11 : 0)) / 2;
            for (int c = 0; c < jobs.size(); c++) {
                final int a = r, b = c;
                var job = jobs.get(c);
                int center = left + 17 + stride * c + stride / 2;
                addRenderableWidget(new Key(center - 10, middle - 10, 20, 20,
                        job.copy("title"), () -> select(a, b)) {
                    @Override protected void paint(GuiGraphicsExtractor g) {
                        int u = getX(), v = getY();
                        boolean picked = a == row && b == col;
                        g.fill(u, v, u + 20, v + 20, isHighlighted() ? LIFT : picked ? ACTIVE : INK);
                        if (picked) g.outline(u - 1, v - 1, 22, 22, COPPER);
                        icon(g, job.icon, u + 2, v + 2);
                        // A physical latch below each socket, legible even in grayscale.
                        if (job.done()) {
                            g.fill(u + 4, v + 17, u + 16, v + 19, CYAN);
                            g.fill(u + 6, v + 16, u + 9, v + 17, CYAN);
                        }
                    }
                });
            }
        }
        notes.reset();
        addRenderableWidget(notes);
        addRenderableWidget(new Key(left, footer, 68, 17, text("next"), this::next));
        if (journal != null) addRenderableWidget(new Key(left + 71, footer, 66, 17, text("book"),
                () -> minecraft.gui.setScreen(journal)));
        addRenderableWidget(new Key(x + w - 58, footer, 51, 17, Component.translatable("gui.done"),
                () -> minecraft.gui.setScreen(null)));
    }

    private int rowTop(int r) { return y + 24 + r * step; }

    private class Key extends Button.Plain {
        Key(int x, int y, int w, int h, Component label, Runnable press) {
            super(x, y, w, h, label, b -> press.run(), DEFAULT_NARRATION);
        }
        protected void paint(GuiGraphicsExtractor g) {
            int u = getX(), v = getY();
            WorkshopTrim.plate(g, new WorkshopDock.Button(WorkshopDock.Tool.PANEL,
                    u, v, getWidth(), getHeight(), -1), isHighlighted() ? LIFT : FACE, 0);
            center(g, getMessage(), u, v + 5, getWidth(), isHighlighted() ? COPPER : PAPER);
        }
        @Override protected void extractContents(GuiGraphicsExtractor g) {
            paint(g);
            if (isFocused() && minecraft.getLastInputType().isKeyboard())
                g.outline(getX(), getY(), getWidth(), getHeight(), PAPER);
        }
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (key.matches(event)) {
            if (!event.repeat()) minecraft.gui.setScreen(null);
            return true;
        }
        int rows = lines.size();
        switch (event.input()) {
            case InputConstants.KEY_LEFT -> select(row, col - 1);
            case InputConstants.KEY_RIGHT -> select(row, col + 1);
            case InputConstants.KEY_UP, InputConstants.KEY_DOWN -> {
                int target = Math.floorMod(row + (event.input() == InputConstants.KEY_UP ? -1 : 1), rows);
                select(target, Math.min(col, lines.get(target).jobs.size() - 1));
            }
            case InputConstants.KEY_HOME -> next();
            case InputConstants.KEY_PAGEUP -> notes.turn(-1);
            case InputConstants.KEY_PAGEDOWN -> notes.turn(1);
            default -> { return super.keyPressed(event); }
        }
        setFocused(null);
        return true;
    }

    @Override public boolean mouseScrolled(double u, double v, double dx, double dy) {
        return notes.scroll(u, v, dy) || super.mouseScrolled(u, v, dx, dy);
    }

    private void icon(GuiGraphicsExtractor g, ItemStack stack, int u, int v) {
        g.item(stack, u, v);
        if (g.mouseX() >= u - 1 && g.mouseX() < u + 17 && g.mouseY() >= v - 1 && g.mouseY() < v + 17)
            hover = new Fieldbook.Symbol(stack, new Rect2i(u - 1, v - 1, 18, 18));
    }

    private void center(GuiGraphicsExtractor g, Component label, int u, int v, int room, int ink) {
        var value = font.plainSubstrByWidth(label.getString(), room - 4);
        g.text(font, value, u + (room - font.width(value)) / 2, v, ink, false);
    }

    private void arrow(GuiGraphicsExtractor g, int u, int end, int v, int color) {
        g.fill(u, v, end, v + 1, color);
        for (int n = 1; n <= 3; n++) {
            g.fill(end - n - 1, v - n, end - n, v - n + 1, color);
            g.fill(end - n - 1, v + n, end - n, v + n + 1, color);
        }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        hover = null;
        int total = 0;
        g.fill(x, y, x + w, y + h, INK);
        g.fill(x, y, x + w, y + 1, COPPER);
        g.fill(x + 1, y + 1, x + w - 1, y + 21, FACE);
        g.fill(left, y + 7, left + 3, y + 16, COPPER);
        g.text(font, title, left + 9, y + 7, PAPER, false);
        for (int r = 0; r < lines.size(); r++) {
            var track = lines.get(r);
            int top = rowTop(r);
            boolean named = step >= 35;
            int mid = top + (step + (named ? 11 : 0)) / 2;
            int complete = 0;
            for (var item : track.jobs) if (item.done()) complete++;
            total += complete;
            int ink = complete == track.jobs.size() ? CYAN : r == row ? COPPER : MUTED;
            g.fill(left, top, right, top + step - 1, r == row ? FACE : 0xff142933);
            g.fill(left, mid - 4, left + 2, mid + 5, ink);
            g.text(font, Integer.toString(r + 1), left + 6, mid - 4, ink, false);
            g.fill(left + 17, mid, right - 5, mid + 1, RAIL);
            if (named) {
                g.text(font, text(track.name), left + 5, top + 2, ink, false);
                String fraction = complete + "/" + track.jobs.size();
                g.text(font, fraction, right - font.width(fraction) - 6, top + 2, ink, false);
            }
        }
        var line = lines.get(row);
        var job = line.jobs.get(col);
        int a = right + 10, size = x + w - a - 9;
        int status = job.done() ? CYAN : COPPER;
        String tally = total + " / " + count;
        g.text(font, tally, x + w - 8 - font.width(tally), y + 7, CYAN, false);
        int stop = x + w - font.width(tally) - 16;
        int tick = Math.min(9, (stop - left - font.width(title) - 16) / count);
        if (tick >= 2) for (int i = 0; i < count; i++)
            g.fill(stop - (count - i) * tick, y + 10, stop - (count - i - 1) * tick - 1, y + 13, i < total ? CYAN : RAIL);
        g.fill(right + 5, y + 24, right + 6, y + h - 28, RAIL);
        var stamp = text(job.done() ? "done" : "open");
        int mark = a + size - font.width(stamp);
        g.text(font, gameText(line.name, mark - a - 4), a, y + 28, MUTED, false);
        g.text(font, stamp, mark, y + 28, status, false);
        g.text(font, font.plainSubstrByWidth(job.copy("title").getString(), size), a, y + 42, PAPER, false);
        int middle = a + size / 2;
        g.fill(a, y + 55, a + size, y + 79, 0xff182e39);
        icon(g, job.feed, a + 7, y + 59);
        arrow(g, a + 27, middle - 13, y + 66, RAIL);
        icon(g, job.machine, middle - 8, y + 59);
        arrow(g, middle + 13, a + size - 27, y + 66, status);
        icon(g, job.product, a + size - 23, y + 59);
        notes.print(g, font, a, y + 85, size, h - 114, job.copy("work"), PAPER, job.copy("why"), CYAN);
        super.extractRenderState(g);
        int room = x + w - 61 - a;
        var keys = Fieldbook.ingredientHint();
        if (keys != null && font.width(keys) <= room)
            center(g, keys, a, y + h - 18, room, MUTED);
        if (hover != null) {
            var tip = hover.stack().getHoverName();
            if (keys != null && font.width(keys) > room)
                tip = tip.copy().append("   ").append(keys);
            g.setTooltipForNextFrame(tip, g.mouseX(), g.mouseY());
        }
    }

    private String gameText(String key, int width) {
        return font.plainSubstrByWidth(text(key).getString(), Math.max(0, width));
    }
}
