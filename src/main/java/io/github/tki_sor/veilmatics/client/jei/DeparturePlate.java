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
import io.github.tki_sor.veilmatics.simulation.RailBill;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
/// A distance ruler, not a throughput estimate. Each sleeper is one
/// checked rail. The mast only protects the portion covered by its setting.
final class DeparturePlate extends ProcessPlate {
    private static final Identifier PARTS = texture("rail_yard_parts");
    private static final int PERIOD = 100;
    private static final int[] POSTS = {4, 8, 16, 32};
    private static final String[] CAPTIONS = {"mount", "station", "cart", "track"};
    private static final int RED = 0xFFF15F40, AMBER = 0xFFECB357;
    private final Component hold = text("mast.stop"), release = text("mast.release");
    private final Component[] scales = {text("mast.span", 4), text("mast.span", 8),
            text("mast.span", 16), text("mast.span", 32)};

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "dispatch_mast", "mast.title", List.of(),
                List.of(stack(Port.TOP, DISPATCH_MAST_ITEM.get(), 1),
                        stack(Port.LEFT, SHUTTLE_DOCK_ITEM.get(), 1),
                        stack(Port.REAR, Items.CHEST_MINECART, 1),
                        stack(Port.BOTTOM, Items.RAIL, 1)), List.of(),
                new ProcessStats(ProcessStats.Power.GRID_IN, RailBill.JOULES,
                        RailBill.PERIOD, RailBill.PERIOD), text("mast.scope"), text("mast.bill"));
    }
    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < CAPTIONS.length; i++) {
            builder.addSlot(CRAFTING_STATION, 4 + i * 20, 97).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("mast.fit." + CAPTIONS[i])));
        }
    }

    DeparturePlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("mast.cart"), text("mast.gap")), new Track(87, 113, 110));
        preview().cycleTicks(PERIOD, now());
    }

    private int scale() { return preview().setting(0, 2); }
    private int obstacle() { return preview().setting(1, 11) + 1; }
    private boolean missed() { return obstacle() > POSTS[scale()]; }
    @Override void selectUpgrade(boolean gap) {
        super.selectUpgrade(gap);
        preview().cycleTicks(PERIOD, now());
    }
    @Override int keyAt(double x, double y) {
        if (y < 75 || y > 94 || x < 6 || x >= 198) return -1;
        return (int)((x - 6) / 48);
    }
    @Override void pressKey(int key) {
        if (key >= 0 && key < POSTS.length) preview().settingAt(0, key);
    }
    @Override boolean regulator(double x, double y) { return x >= 35 && x < 196 && y >= 26 && y < 72; }
    @Override void adjust(double x, double y) {
        preview().settingAt(1, Math.clamp((int)((x - 35) / 5), 0, 31));
    }

    @Override Component stage(double phase) {
        if (missed()) return text("mast.limited");
        return phase < .5 ? hold : release;
    }

    @Override Component inspectionLabel(double phase) {
        return text("mast.reach", obstacle(), POSTS[scale()]);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        double phase = frame.phase();
        boolean closed = phase < .5 && !missed();
        boolean show = phase < .5 || missed();
        int stop = upgraded() ? AMBER : RED;
        int signal = closed ? stop : missed() ? SILVER : MINT;
        int distance = obstacle();
        int edge = 35 + POSTS[scale()] * 5;
        for (int i = 0; i < 32; i++) {
            int x = 35 + 5 * i;
            int rgb = x < edge ? 0xFF90A6B1 : 0xFF425061;
            if (!show || i != distance - 1 || !upgraded()) {
                g.fill(x, 51, x+5, 53, rgb);
                g.fill(x, 56, x+5, 58, rgb);
                g.fill(x+1, 50, x+3, 59, rgb);
            }
        }
        int bx = 32 + 5 * distance;
        g.fill(35, 64, edge, 66, signal);
        g.fill(edge-1, 60, edge+1, 68, signal);
        g.fill(35, 60, 36, 68, signal);
        g.fill(7, 29, 13, 59, 0xFF728E9A);
        g.fill(5, 51, 15, 59, INK);
        g.fill(5, 30, 15, 39, INK);
        g.fill(7, 32, 13, 37, signal);
        for (int i = 0; i < 14; i++) {
            int x = 10+i, y = 28 - (closed ? 0 : i / 2);
            g.fill(x, y, x+1, y+4, i == 8 || i == 9 ? PAPER : RED);
        }
        if (show) {
            if (!upgraded() && bx >= 48)
                g.blit(GuiPipeline.TEXTURED, PARTS, Math.min(181,bx-10), 36, 0, 0, 21, 15, 128, 64);
            g.fill(bx-2, 49, bx+3, 60, stop);
        }
        g.fill(bx-1, 60, bx+2, 70, PAPER);
        g.fill(bx-3, 68, bx+4, 71, PAPER);
        int train = closed || missed() ? 15 : 15 + (int)(315 * (phase-.5));
        g.blit(GuiPipeline.TEXTURED, PARTS, train, 36, 0, 0, 21, 15, 128, 64);
        for (int i = 0; i < POSTS.length; i++) {
            int x = 30 + 48 * i;
            g.fill(x-21, 76, x+21, 92, i == scale() ? 0xFF4D655F : INK);
            ProcessArt.text(g, scales[i], x, 80, 40, overKey(i) ? PAPER : i == scale() ? MINT : SILVER);
        }
        ProcessArt.text(g, inspectionLabel(phase), 143, 98, 112, signal);
        int pos = 87 + Math.round(110 * frame.phase());
        g.fill(87, 113, pos+1, 114, GOLD);
        g.fill(pos, 110, pos+1, 117, PAPER);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean gap, Ratings ignored) {
        tip.add(text(gap ? "mast.gap_hint" : "mast.cart_hint"));
    }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (x < 82 && y > 93) return;
        int key = keyAt(x, y);
        if (key >= 0) tip.add(text("mast.dial", POSTS[key]));
        else tip.add(text("mast.drag"));
        tip.add(text(missed() ? "mast.short" : "mast.scope"));
        tip.add(text("mast.bill"));
    }
}
