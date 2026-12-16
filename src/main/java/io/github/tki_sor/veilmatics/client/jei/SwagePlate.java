package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.rail;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import io.github.tki_sor.veilmatics.server.SwageBlock;
import io.github.tki_sor.veilmatics.server.SwageBlock.Die;
import net.minecraft.world.item.ItemStack;

/// Each registered recipe has just its own ingredient and real output.
/// The ghost of the sibling die can join the trial without making the
/// other metal a JEI requirement. The spare shoulder cannot double power.
final class SwagePlate extends ProcessPlate {
    private static final int BRASS = 0xffffbc7e, FERROUS = 0xffc6d7dc;
    private static final ItemStack[] EXAMPLE = {
            new ItemStack(Die.IRON.grain), new ItemStack(Die.IRON.bar),
            new ItemStack(Die.COPPER.grain), new ItemStack(Die.COPPER.bar)};
    private static final Component[] GRADUATION = {
            Component.literal("0/9"), Component.literal("1/9"), Component.literal("2/9"),
            Component.literal("3/9"), Component.literal("4/9"), Component.literal("5/9"),
            Component.literal("6/9"), Component.literal("7/9"), Component.literal("8/9"),
            Component.literal("9/9")};
    private static final Component OPEN = text("swage.open"), CLOSED = text("swage.shut");
    private static final Component AGAIN = text("swage.double"), SOURCE = text("swage.upstream");
    private final int focus;
    private int slide;
    private final MineralDraft order = new MineralDraft();
    private static final Component BLEND = text("swage.paper.open");
    private boolean drafting;

    @Override boolean stalled() { return drafting || super.stalled(); }
    @Override Component displayTitle() { return drafting ? order.title() : super.displayTitle(); }

    static MachineRecipe recipe(boolean iron) {
        var die = iron ? Die.IRON : Die.COPPER;
        var metal = iron ? "iron" : "copper";
        return card(Machine.MINING, "swage_" + metal, "swage." + metal,
                List.of(stack(Port.REAR, die.grain, SwageBlock.PIECES)),
                List.of(stack(Port.BOTTOM, ContentRegistry.SWAGE_MILL_ITEM.get(), 1)),
                List.of(stack(iron ? Port.FRONT : Port.RIGHT, die.bar, 1)),
                new ProcessStats(ProcessStats.Power.GRID_IN, SwageBlock.WORK_J, SwageBlock.CYCLE, 0),
                text("swage.cost"), text("swage.rule"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        int top = recipe.id().getPath().endsWith("_iron") ? 28 : 64;
        ProcessIndicators.stack(builder, INPUT, recipe.inputs().getFirst(), 6, top);
        ProcessIndicators.stack(builder, OUTPUT, recipe.outputs().getFirst(), 182, top);
        ProcessIndicators.retained(builder, recipe.kept().getFirst(), 5, 98, text("swage.refit"));
    }

    SwagePlate(MachineRecipe recipe) {
        super(recipe, null, new Track(124, 113, 74));
        focus = recipe.id().getPath().endsWith("_iron") ? 0 : 1;
    }

    void inspect(int display, boolean lastCopper, MachinePorts.Role fault) {
        preview().settingAt(0, Die.IRON.filled(display));
        preview().settingAt(1, Die.COPPER.filled(display));
        preview().settingAt(2, fault == MachinePorts.Role.PRODUCT ? 1 : fault == MachinePorts.Role.BYPRODUCT ? 2 : 0);
        preview().settingAt(3, lastCopper ? 0 : 1);
        sync();
    }

    private int charge(int side) { return preview().setting(side, focus == side ? SwageBlock.PIECES : 0); }
    private int locks() { return preview().setting(2, 0); }
    private boolean closed(int side) { return (locks() & (1 << side)) != 0; }
    private boolean live(int side) { return !closed(side) && charge(side) == SwageBlock.PIECES; }
    private boolean tandem() { return live(0) && live(1); }

    private void sync() {
        if (!live(0) && !live(1)) preview().load(0, now());
        else preview().cycleTicks((tandem() ? 2 : 1) * SwageBlock.CYCLE, now());
    }

    private int cycle(double phase) {
        if (tandem()) return preview().setting(3, focus) ^ (phase >= .5 ? 1 : 0);
        return live(0) ? 0 : live(1) ? 1 : -1;
    }

    @Override int keyAt(double x, double y) {
        if (drafting) return order.keyAt(x, y);
        if (inside(x, y, 76, 48, 52, 12)) return 5;
        for (int i = 0; i <= 1; i++) {
            if (inside(x, y, 130, 24 + 36 * i, 31, 24)) return i;
            if (i != focus && (inside(x, y, 3, 25 + 36 * i, 22, 22)
                    || inside(x, y, 179, 25 + 36 * i, 22, 22))) return 4;
        }
        if (inside(x, y, 26, 94, 43, 24)) return 2;
        return inside(x, y, 71, 94, 46, 24) ? 3 : -1;
    }

    @Override void pressKey(int key) {
        if (key == 5) {
            drafting = !drafting;
            if (drafting) order.open(charge(0), charge(1));
            return;
        }
        if (drafting) { order.press(key); return; }
        if (key == 3) {
            MachineBook.open(Machine.MINING.recipeId(focus == 0 ? "riffle_iron" : "riffle_copper"));
            return;
        }
        if (key == 4) {
            MachineBook.open(Machine.MINING.recipeId(focus == 0 ? "swage_copper" : "swage_iron"));
            return;
        }
        if (key == 2) {
            preview().settingAt(0, 9);
            preview().settingAt(1, 9);
            preview().settingAt(2, 0);
        } else preview().settingAt(2, locks() ^ (1 << key));
        sync();
    }

    @Override boolean regulator(double x, double y) {
        if (drafting) return order.slider(x, y);
        return inside(x, y, 27, 22, 47, 28) || inside(x, y, 27, 58, 47, 28);
    }
    @Override void beginAdjust(double x, double y) {
        if (drafting) { order.begin(x, y); return; }
        slide = y < 54 ? 0 : 1;
        adjust(x, y);
    }
    @Override void adjust(double x, double y) {
        if (drafting) { order.adjust(x); return; }
        preview().settingAt(slide, Math.clamp((int) Math.round((x - 30) * 9 / 41), 0, 9));
        sync();
    }

    @Override Component stage(double phase) {
        int side = cycle(phase);
        if (side < 0) return text("swage.wait");
        return text(side == 0 ? "swage.fe_step" : "swage.cu_step");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (drafting) { order.describe(tip, key, x, y); return; }
        if (key == 5) tip.add(text("swage.paper.hint"));
        else if (key == 2) tip.add(text("swage.fill"));
        else if (key == 3) tip.add(text("swage.source"));
        else if (key == 4) tip.add(text("swage.other"));
        else if (key != -1) tip.add(text(closed(key) ? "swage.resume" : "swage.stop"));
        else if (regulator(x, y)) tip.add(text("swage.adjust", charge(y < 54 ? 0 : 1)));
        else if (inside(x, y, 74, 20, 101, 69)) tip.add(text("swage.cadence", tandem() ? 60 : 120));
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        if (drafting) {
            // R and U still refer to the real native slots for the focused
            // metal. The other pair identifies the second row, not a recipe.
            int y = 28 + 36 * (1 - focus);
            g.item(EXAMPLE[2 * (1 - focus)], 6, y);
            g.item(EXAMPLE[2 * (1 - focus) + 1], 182, y);
            g.fill(4, y - 2, 24, y + 18, 0x4413232d);
            g.fill(180, y - 2, 200, y + 18, 0x4413232d);
            order.draw(g, this);
            return;
        }
        g.fill(76, 48, 128, 60, overKey(5) ? 0xff805937 : 0xff48362d);
        ProcessArt.text(g, BLEND, 102, 50, 48, GOLD);
        int active = cycle(frame.phase());
        float half = tandem() ? (frame.phase() < .5f ? frame.phase() * 2f : frame.phase() * 2f - 1f) : frame.phase();
        for (int side = 0; side < 2; side++) {
            int y = 36 + 36 * side;
            if (side != focus) {
                g.item(EXAMPLE[side * 2], 6, y - 8);
                g.item(EXAMPLE[side * 2 + 1], 182, y - 8);
                g.fill(4, y - 10, 24, y + 10, overKey(4) ? 0x221d3c49 : 0x6613232d);
                g.fill(180, y - 10, 200, y + 10, overKey(4) ? 0x221d3c49 : 0x6613232d);
            }
            int mat = side == 0 ? FERROUS : BRASS;
            boolean blocked = closed(side);
            int fill = charge(side);
            for (int i = 0; i < 9; i++) {
                int x = 29 + (i % 3) * 7, v = y - 11 + (i / 3) * 6;
                int hue = i < fill ? mat : 0xff344d57;
                g.fill(x, v, x + 5, v + 4, hue);
                if (i < fill) g.fill(x, v + 3, x + 5, v + 4, side == 0 ? 0xff798887 : 0xffa75f3d);
            }
            ProcessArt.text(g, GRADUATION[fill], 61, y - 7, 21, mat);
            g.fill(30, y + 9, 72, y + 10, 0xff3e6269);
            int handle = 30 + Math.round(fill * 41 / 9f);
            g.fill(handle - 1, y + 7, handle + 2, y + 12, adjusting() && slide == side ? PAPER : MINT);
            stamp(g, active == side ? half : 0, y, fill, mat);
            g.fill(130, y - 11, 161, y + 11, blocked ? 0xff662f2d : overKey(side) ? 0xff325667 : INK);
            ProcessArt.text(g, blocked ? CLOSED : OPEN, 145, y - 4, 28, blocked ? RED : MINT);
            g.fill(130, y + 9, 161, y + 11, blocked ? RED : active == side ? MINT : 0xff386569);
            if (active == side && half >= .57f) {
                int x = 161 + Math.round((half - .57f) * 17);
                g.fill(x, y - 2, x + 9, y + 3, mat);
                g.fill(x + 1, y - 3, x + 8, y - 2, PAPER);
            }
        }
        for (int k = 0; k < 2; k++) {
            int px = 26 + k * 45;
            g.fill(px, 94, px + 43, 118, overKey(k + 2) ? 0xff35575f : INK);
            ProcessArt.text(g, k == 0 ? AGAIN : SOURCE, px + 21, 102, 40, k == 0 ? GOLD : PAPER);
        }
        ProcessArt.text(g, rates().power(), 141, 97, 38, GOLD);
        ProcessArt.text(g, rates().duration(), 181, 97, 35, SILVER);
        rail(g, 124, 113, 74, frame.phase(), active < 0 ? RED : MINT);
    }

    private static void stamp(GuiGraphicsExtractor g, float p, int y, int fill, int ink) {
        int cut = 81 + Math.round(39 * Math.clamp(p / .56f, 0, 1));
        if (cut > 81) {
            int retreat = Math.round(43 * Math.clamp((p - .56f) / .38f, 0, 1));
            if (81 + retreat < cut) g.fill(81 + retreat, y + 1, cut, y + 4, ink);
        }
        for (int i = 0; i < fill; i++) {
            int x = 84 + 4 * i;
            if (x >= cut) g.fill(x, y, x + 3, y + 4, ink);
        }
        int x = cut - Math.round(39 * Math.clamp((p - .56f) / .44f, 0, 1));
        int up = p > .56f ? 4 : 0;
        int v = y - 2 - up;
        g.fill(x - 5, v - 3, x + 6, v + 3, 0xff314d56);
        g.fill(x - 4, v - 4, x + 5, v + 2, 0xffaabbad);
        g.fill(x - 3, v - 3, x + 4, v + 1, 0xff435e62);
        int mark = (int) Math.round(Math.cos(p * Math.TAU * 2) * 2);
        g.fill(x + mark, v - 2, x + mark + 1, v, GOLD);
    }
}
