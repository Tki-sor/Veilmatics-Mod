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
import io.github.tki_sor.veilmatics.server.PoweredMineBlock.SortingRoute;
import io.github.tki_sor.veilmatics.server.RiffleBlock;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// The two JEI outputs never move. The physical cut feeding each one does.
/// A jam stays attached to its machine socket, even when the ore changes.
final class RifflePlate extends ProcessPlate {
    private static final SortingRoute[] CHOICES = SortingRoute.values();
    private static final Component[] KNOBS = {text("riffle.default"), text("riffle.iron"), text("riffle.copper")};
    private static final Component PRIMARY = text("riffle.primary"), TAIL = text("riffle.tail");
    private static final int WATER_LOW = 0xff286075, WATER_HIGH = 0xff4ab3c6;
    private final boolean iron, crushed;
    private int lastVolume = -1;
    private Component level = Component.empty();

    static MachineRecipe recipe(boolean iron, boolean crushed) {
        String metal = iron ? "iron" : "copper";
        var feed = crushed ? (iron ? ContentRegistry.CRUSHED_IRON.get() : ContentRegistry.CRUSHED_COPPER.get())
                : (iron ? Items.RAW_IRON : Items.RAW_COPPER);
        String id = (crushed ? "crushed_" : "") + metal;
        return card(Machine.MINING, "riffle_" + id, "riffle." + (crushed ? id : metal + "_ore"),
                List.of(stack(Port.REAR, feed, 1)),
                List.of(stack(Port.BOTTOM, ContentRegistry.RIFFLE_TABLE_ITEM.get(), 1)),
                List.of(stack(Port.FRONT, iron ? Items.IRON_NUGGET : Items.COPPER_NUGGET, RiffleBlock.yieldOf(true, crushed)),
                        stack(Port.RIGHT, iron ? Items.COPPER_NUGGET : Items.IRON_NUGGET, RiffleBlock.yieldOf(false, crushed))),
                new ProcessStats(ProcessStats.Power.GRID_IN, RiffleBlock.WORK_J, RiffleBlock.CYCLE, 0),
                List.of(MachineRecipes.waterInput(RiffleBlock.WASH_MB)),
                text(crushed ? "riffle.enriched" : "riffle.how"), text("riffle.units"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        ProcessIndicators.stack(builder, INPUT, recipe.inputs().getFirst(), 6, 27);
        ProcessIndicators.retained(builder, recipe.kept().getFirst(), 33, 27, text("riffle.setup"));
        ProcessLayout.liquid(builder, recipe.liquids().getFirst(), bucket, "riffle.inlet", 7, 55, 14, 27)
                .addRichTooltipCallback(ProcessLayout.hint(text("riffle.wash")));
        for (int lane = 0; lane < 2; lane++)
            ProcessIndicators.stack(builder, OUTPUT, recipe.outputs().get(lane), 181, 28 + 36 * lane);
    }

    RifflePlate(MachineRecipe recipe) {
        super(recipe, null, new Track(125, 113, 73));
        iron = recipe.id().getPath().endsWith("_iron");
        crushed = recipe.id().getPath().contains("crushed_");
    }

    void inspect(int mode, int mb, MachinePorts.Role fault) {
        preview().settingAt(0, Math.clamp(mode, 0, CHOICES.length - 1));
        preview().settingAt(1, Math.clamp(mb, 0, ProcessWater.CAPACITY_MB));
        preview().settingAt(2, fault == MachinePorts.Role.PRODUCT ? 1 : fault == MachinePorts.Role.BYPRODUCT ? 2 : 0);
        sync();
    }

    private int mode() { return preview().setting(0, 0); }
    private int water() { return preview().setting(1, 1000); }
    private int jams() { return preview().setting(2, 0); }
    private boolean carriesRichCut(int lane) { return (lane == 0) == (CHOICES[mode()].ironFirst(iron) == iron); }
    private boolean blocked(int lane) { return (jams() & (lane == 0 ? 1 : 2)) != 0; }
    private void sync() { preview().load(water() < RiffleBlock.WASH_MB || jams() != 0 ? 0 : 100, now()); }

    @Override int keyAt(double x, double y) {
        if (inside(x, y, 3, 95, 114, 23)) return (int) ((x - 3) / 38);
        for (int i = 0; i < 2; i++) if (inside(x, y, 114, 26 + i * 36, 34, 19)) return 3 + i;
        return -1;
    }

    @Override void pressKey(int key) {
        if (key < 3) preview().settingAt(0, key);
        else preview().settingAt(2, jams() ^ (1 << (key - 3)));
        sync();
    }

    @Override boolean regulator(double x, double y) { return inside(x, y, 26, 47, 29, 42); }
    @Override void adjust(double x, double y) {
        int marks = (int) Math.round((83 - y) / 2);
        preview().settingAt(1, Math.clamp(marks * RiffleBlock.WASH_MB, 0, ProcessWater.CAPACITY_MB));
        sync();
    }

    @Override Component stage(double phase) {
        return text(phase < .2 ? "riffle.load" : phase < .7 ? "riffle.float" : "riffle.send");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (key >= 3) tip.add(text(blocked(key - 3) ? "riffle.unjam" : "riffle.jam"));
        else if (key >= 0) tip.add(text("riffle.mode." + CHOICES[key].getSerializedName()));
        else if (regulator(x, y)) tip.add(text("riffle.drag", water(), water() / RiffleBlock.WASH_MB));
        else if (inside(x, y, 55, 19, 125, 72)) tip.add(text("riffle.tie"));
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float phase = stalled() ? 0 : frame.phase();
        int wet = water();
        if (wet != lastVolume) {
            level = Component.literal(wet + " mB");
            lastVolume = wet;
        }
        int height = (int) Math.ceil(32.0 * wet / ProcessWater.CAPACITY_MB);
        if (wet > 0) {
            g.fill(33, 83 - height, 44, 83, WATER_LOW);
            g.fill(33, 83 - height, 44, 84 - height, WATER);
        }
        g.fill(44, 82 - height, 50, 84 - height, adjusting() ? PAPER : GOLD);
        ProcessArt.text(g, level, 83, 22, 51, wet >= RiffleBlock.WASH_MB ? WATER : RED);

        int yaw = Math.round(2 * (float) Math.sin(phase * Math.PI * 10));
        for (int i = 0; i < 2; i++) {
            int y = 35 + i * 36, center = y + (i == 0 ? 4 : -4);
            int tint = i == 0 ? MINT : GOLD;
            g.fill(58 + yaw, center - 7, 111 + yaw, center + 8, INK);
            g.fill(59 + yaw, center - 6, 110 + yaw, center + 6, wet == 0 ? 0xff34484c : WATER_LOW);
            for (int k = 0; k < 6; k++) {
                int tooth = 61 + yaw + k * 8;
                g.fill(tooth, center - 6, tooth + 2, center + 6, 0xff253e46);
                g.fill(tooth, center - 5, tooth + 1, center + 5, 0xff798b86);
                if (!stalled()) {
                    int rip = 60 + yaw + (int) ((k * 8 + phase * 87) % 47);
                    g.fill(rip, center - 4, rip + 3, center - 3, WATER_HIGH);
                }
            }
            g.fill(59 + yaw, center + 5, 112 + yaw, center + 6, tint);
            if (!stalled()) particles(g, phase, i, center, y);
            boolean jam = blocked(i);
            g.fill(114, y - 9, 148, y + 10, jam ? 0xff713930 : overKey(i + 3) ? 0xff2b5360 : INK);
            g.fill(115, y + 8, 147, y + 9, jam ? RED : tint);
            ProcessArt.text(g, i == 0 ? PRIMARY : TAIL, 131, y - 4, 29, jam ? RED : tint);
            int exit = carriesRichCut(i) ? 35 : 71;
            if (jam) {
                for (int k = 0; k < 4; k++)
                    g.fill(111, y - 7 + k * 4, 114, y - 5 + k * 4, RED);
            }
            int rail = carriesRichCut(i) == iron ? PAPER : GOLD;
            for (int x = 0; x < 29; x++) {
                int segment = y + (exit - y) * Math.clamp(x - 4, 0, 20) / 20;
                g.fill(148 + x, segment - 2, 149 + x, segment + 3, INK);
                g.fill(148 + x, segment, 149 + x, segment + 1, jam ? RED : rail);
            }
        }
        for (int i = 0; i < 3; i++) {
            int x = 3 + i * 38;
            g.fill(x, 95, x + 37, 118, mode() == i ? 0xff285653 : overKey(i) ? 0xff334b56 : INK);
            if (mode() == i) g.fill(x + 1, 116, x + 36, 117, MINT);
            ProcessArt.text(g, KNOBS[i], x + 18, 102, 34, mode() == i ? MINT : PAPER);
        }
        if (stalled()) ProcessArt.text(g, text(wet < RiffleBlock.WASH_MB ? "riffle.low" : "riffle.lock"), 161, 97, 76, RED);
        else {
            ProcessArt.text(g, rates().power(), 141, 97, 36, GOLD);
            ProcessArt.text(g, rates().duration(), 181, 97, 36, SILVER);
        }
        rail(g, 125, 113, 73, phase, stalled() ? RED : MINT);
    }

    private void particles(GuiGraphicsExtractor g, float p, int lane, int y, int exit) {
        boolean heavy = carriesRichCut(lane);
        int count = RiffleBlock.yieldOf(heavy, crushed);
        for (int k = 0; k < count; k++) {
            float shift = Math.clamp((p - (count > 6 ? .02f : .04f) * k) * 1.35f, 0, 1);
            if (shift == 0 || p > .98f) continue;
            int x = 60 + Math.round(49 * shift);
            int h = y + ((k % 3) - 1) * 3 + Math.round((exit - y) * shift);
            g.fill(x, h, x + 4, h + 3, heavy == iron ? 0xff696a70 : 0xff803727);
            g.fill(x, h, x + 3, h + 2, heavy == iron ? PAPER : GOLD);
        }
    }
}
