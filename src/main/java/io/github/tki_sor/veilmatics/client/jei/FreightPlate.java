package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.FreightHubEntity.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.server.FreightGateEntity;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// Three individually dispatched ingots on the same six-edge roller cross.
/// The filters, bins and playhead belong to this JEI page, not the world.
final class FreightPlate extends ProcessPlate {
    private static final int ANY = 3, BIN = 6, SAMPLE = 3, EDGES = 6;
    private static final int TICKS = journeyTicks(EDGES), COST = journeyJ(EDGES, 1);
    private static final int HUB = 49, CROSS = 103, MIDDLE = 70, STEP = 18;
    private static final int BED = 0xFF1C3440, BAR = 0xFF496270, RIM = 0xFF76919B, COPPER = 0xFFAC663F;
    private static final Component ENERGY = Component.literal(EngineeringUnits.energy(COST));
    private static final Component TIME = Component.literal(EngineeringUnits.duration(Electrical.seconds(TICKS)));
    private static final String[] FIT = {"hub", "deck", "gate", "power"};
    private final ItemStack[] goods = {new ItemStack(Items.COPPER_INGOT), new ItemStack(Items.IRON_INGOT),
            new ItemStack(Items.GOLD_INGOT)};
    private final ItemStack bin = new ItemStack(WORKS_CRATE_ITEM.get());
    private int current;
    private boolean waiting;

    private static Component label(String key, Object... args) {
        return MachineRecipe.text("marshalling." + key, args);
    }

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "freight", "marshalling.title", List.of(),
                List.of(stack(Port.TOP, FREIGHT_HUB_ITEM.get(), 1), stack(Port.FRONT, FREIGHT_GALLERY_ITEM.get(), 9),
                        stack(Port.RIGHT, FREIGHT_GATE_ITEM.get(), 3), stack(Port.BOTTOM, POWER_CABLE_ITEM.get(), 1)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN, 3 * COST, 3 * TICKS, 0),
                label("feed"), label("priority"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < FIT.length; i++)
            builder.addSlot(CRAFTING_STATION, 5 + i * 20, 25).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(label(FIT[i])));
    }

    FreightPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(6, 115, 69));
    }

    private static int y(int lane) { return MIDDLE + (lane - 1) * 35; }
    private static int end(int lane) { return lane == 1 ? CROSS + 3 * STEP : CROSS; }
    private static int binX(int lane) { return lane == 1 ? 191 : 143; }
    private int filters() { return preview().setting(0, ANY << 2 | 1 << 4); }
    private int sample(int lane) { return filters() >> (2 * lane) & 3; }
    private boolean full(int lane) { return (preview().setting(1, 0) & 1 << lane) != 0; }

    /// The server sorts outlets north to south, advances the cursor only on
    /// dispatch, and prefers a matching sample over any available open bin.
    private int route(int until) {
        int cursor = 0, chosen = -1;
        for (int piece = 0; piece <= until; piece++) {
            chosen = -1;
            for (int k = 0; k < 3; k++) {
                int lane = (cursor + k) % 3;
                if (full(lane)) continue;
                int filter = sample(lane);
                if (filter == piece) {
                    chosen = lane;
                    break;
                }
                if (filter == ANY && chosen < 0) chosen = lane;
            }
            if (chosen >= 0) cursor = (chosen + 1) % 3;
        }
        return chosen;
    }

    @Override int keyAt(double x, double v) {
        if (v >= 61 && v < 79 && x >= 1 && x < 40) return (int) (x - 1) / 13;
        for (int i = 0; i < 3; i++) {
            if (Math.abs(v - y(i)) > 13) continue;
            if (Math.abs(x - (end(i) + 12)) <= 9) return SAMPLE + i;
            if (x >= binX(i) - 11 && x < (i == 1 ? 203 : 201)) return BIN + i;
        }
        return -1;
    }

    @Override void pressKey(int key) {
        if (key >= BIN) preview().settingAt(1, preview().setting(1, 0) ^ 1 << (key - BIN));
        else if (key >= SAMPLE) {
            int lane = key - SAMPLE, shift = 2 * lane;
            int next = (sample(lane) + 1) & 3;
            preview().settingAt(0, (filters() & ~(3 << shift)) | next << shift);
        } else current = key;
        waiting = false;
        long clock = now();
        preview().seek((current + .001) / 3, clock);
        preview().togglePause(clock);
    }

    @Override boolean stalled() { return waiting; }
    @Override Component displayTitle() { return waiting ? label("hold", goods[current].getHoverName()) : recipe.title(); }
    @Override Component stage(double phase) {
        int part = Math.min(2, (int) (phase * 3));
        int lane = route(part);
        return label(lane < 0 ? "hold" : sample(lane) == ANY ? "spare" : "match", goods[part].getHoverName());
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double v) {
        int key = keyAt(x, v);
        if (key >= BIN) {
            tip.add(label(full(key - BIN) ? "unload" : "fill"));
            tip.add(label("priority"));
        } else if (key >= SAMPLE) {
            int filter = sample(key - SAMPLE);
            tip.add(filter == ANY ? label("any") : label("only", goods[filter].getHoverName()));
            tip.add(label("change"));
            tip.add(Component.translatable("tooltip.veilmatics.item.freight_gate.sample"));
        } else if (key >= 0) tip.add(label("send", goods[key].getHoverName()));
        else if (x < 83 && v >= 83) tip.add(label("cost", EDGES, ENERGY, TIME, EngineeringUnits.power(RATED_W)));
        else if (waiting) tip.add(label("resume"));
        else tip.add(label("feed"));
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xFF12232B);
        for (int i = 0; i < FIT.length; i++) {
            int left = 3 + i * 20;
            g.fill(left, 23, left + 19, 43, BAR);
            g.fill(left + 1, 24, left + 18, 42, INK);
        }
        g.fill(45, 43, 53, 66, INK);
        g.fill(47, 43, 51, 66, COPPER);
        g.fill(47, 43, 48, 66, GOLD);
    }

    /// A single roller bed turns through the centre drum. Teal side rails
    /// indicate the whole reserved path; only the engaged rollers advance.
    private static void rollers(GuiGraphicsExtractor g, int x, int y, int length, int dy, boolean lit, int step) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        if (dy != 0) pose.rotate(dy * (float) (Math.PI / 2));
        g.fill(0, -7, length, 8, INK);
        g.fill(0, -6, length, 7, BED);
        g.fill(0, -6, length, -5, lit ? MINT : BAR);
        g.fill(0, 5, length, 6, lit ? MINT : BAR);
        for (int i = 0; i + 3 <= length; i += 4) {
            g.fill(i, -4, i + 3, 4, lit ? RIM : BAR);
            int bead = i + (lit ? step % 3 : 0);
            g.fill(bead, -4, bead + 1, 4, lit ? PAPER : RIM);
        }
        pose.popMatrix();
    }

    private static void icon(GuiGraphicsExtractor g, ItemStack stack, float x, float y, int size) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x - size * .5f, y - size * .5f);
        pose.scale(size / 16f);
        g.item(stack, 0, 0);
        pose.popMatrix();
    }

    private void socket(GuiGraphicsExtractor g, int lane, boolean active, boolean arrived) {
        int y = y(lane), end = end(lane), x = end + 12, binX = binX(lane);
        int match = sample(lane);
        boolean full = full(lane);
        int ink = full ? GOLD : active ? MINT : RIM;
        g.fill(end - 6, y - 9, binX, y + 10, INK);
        g.fill(end - 5, y - 8, binX, y + 8, BED);
        g.fill(end - 5, y - 8, binX, y - 6, COPPER);
        g.fill(end - 5, y + 6, binX, y + 8, COPPER);
        g.fill(end - 4, y - 8, end + 1, y - 7, GOLD);
        g.fill(x - 9, y - 10, x + 10, y + 10, overKey(SAMPLE + lane) ? PAPER : ink);
        g.fill(x - 8, y - 9, x + 9, y + 9, INK);
        if (match < ANY) icon(g, goods[match], x, y, 14);
        else {
            for (int k = 0; k < 3; k++) {
                int left = x - 5 + k * 4;
                g.fill(left, y - 3, left + 2, y + 4, k == 0 ? GOLD : k == 1 ? SILVER : MINT);
            }
        }
        int color = overKey(BIN + lane) ? PAPER : ink;
        g.fill(binX - 11, y - 12, binX + 11, y + 13, color);
        g.fill(binX - 10, y - 11, binX + 10, y + 12, BED);
        icon(g, bin, binX, y - 1, arrived ? 20 : 17);
        for (int i = 0; i < 5; i++) {
            int left = binX - 9 + i * 4;
            g.fill(left, y + 8, left + 3, y + 11, full || i < (arrived ? 3 : 2) ? color : INK);
        }
        if (lane != 1) {
            text(g, full ? label("full") : label("room"), 178, y - 4, 45, color);
            if (overKey(BIN + lane)) g.fill(160, y + 6, 198, y + 7, color);
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float run = 3 * frame.phase();
        current = Math.min(2, (int) run);
        int lane = route(current);
        waiting = lane < 0;
        if (waiting && !preview().paused()) preview().seek((current + .001) / 3, now());
        float tick = waiting ? 0 : (run - current) * TICKS;
        float slide = Math.clamp((tick - TICKS + FreightGateEntity.SLIDE) / FreightGateEntity.SLIDE, 0, 1);
        int step = (int) (tick * 1.5f);
        g.fill(1, 60, HUB + 6, 81, INK);
        g.fill(1, 61, HUB + 6, 79, BED);
        for (int i = 0; i < 3; i++) {
            int x = 7 + i * 13;
            icon(g, goods[i], x + .5f, MIDDLE, overKey(i) ? 14 : 12);
            g.fill(x - 5, 78, x + 6, 80, overKey(i) || current == i ? GOLD : BAR);
        }
        rollers(g, HUB, MIDDLE, CROSS - HUB, 0, !waiting, step);
        rollers(g, CROSS, MIDDLE, 3 * STEP, 0, lane == 1, step);
        for (int dir = -1; dir <= 1; dir += 2)
            rollers(g, CROSS, MIDDLE, 35, dir, lane == 1 + dir, step);
        for (int i = 0; i < 3; i++) socket(g, i, lane == i, lane == i && slide > .5f);
        for (int x = HUB; x <= CROSS; x += CROSS - HUB) {
            int r = x == HUB ? 10 : 7;
            g.fill(x - r, MIDDLE - r, x + r, MIDDLE + r, COPPER);
            g.fill(x - r + 1, MIDDLE - r + 1, x + r - 1, MIDDLE + r - 1, INK);
            g.fill(x - r + 2, MIDDLE - r + 2, x + r - 2, MIDDLE + r - 2, BED);
            g.fill(x - 4, MIDDLE - r, x + 4, MIDDLE - r + 2, waiting ? GOLD : MINT);
        }
        if (!waiting) {
            int dx = lane == 1 ? 1 : 0, dy = lane - 1;
            for (int i = 0; i < 4; i++) {
                int u = CROSS + (2 - i) * dx, v = MIDDLE + (2 - i) * dy;
                g.fill(u - i * (1 - dx), v - i * dx, u + i * (1 - dx) + 1, v + i * dx + 1, MINT);
            }
        }
        float path = Math.clamp((tick - LOAD_TICKS) / (TICKS - LOAD_TICKS - FreightGateEntity.SLIDE), 0, 1);
        float distance = path * (EDGES - .5f) + .5f * slide;
        float x = HUB + STEP * (lane == 1 ? distance : Math.min(3, distance));
        float y = MIDDLE + Math.max(0, distance - 3) * (lane - 1) * 35 / 3f;
        g.fill((int) x - 6, (int) y + 2, (int) x + 6, (int) y + 6, INK);
        icon(g, goods[current], x, y - 1, 15);
        g.fill(4, 91, 77, 106, INK);
        g.fill(4, 91, 6, 106, waiting ? BAR : MINT);
        text(g, ENERGY, 24, 95, 32, SILVER);
        text(g, TIME, 59, 95, 34, PAPER);
        int elapsed = Math.round(frame.phase() * 69);
        g.fill(6, 114, 76, 117, BAR);
        g.fill(6, 115, 7 + elapsed, 116, MINT);
        for (int i = 0; i <= 3; i++) g.fill(6 + i * 23, 113, 7 + i * 23, 118, RIM);
        g.fill(5 + elapsed, 112, 7 + elapsed, 119, GOLD);
    }
}
