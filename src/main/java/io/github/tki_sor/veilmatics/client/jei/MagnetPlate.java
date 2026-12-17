package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.MagneticSeparatorBlock.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.MagnetCutaway;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// Turn the drum to scrub the cut, or close either chute. Only the preview
/// changes; JEI can still identify all ingredients while a chute is closed.
final class MagnetPlate extends ProcessPlate {
    private static final Component RATE = Component.literal((1200 / CYCLE) + "/min");
    private static final Component WATER_COST = Component.literal(WASH_MB + " mB");
    private static final Component PIPES = hint("feed"), OUTLETS = hint("cuts");

    private static Component hint(String key) {
        return Component.translatable("tooltip.veilmatics.item.magnetic_separator." + key);
    }

    static MachineRecipe recipe() {
        return card(Machine.MINING, "magnet", "magnet.split",
                List.of(stack(Port.REAR, Items.SAND, GRAINS)),
                List.of(stack(Port.BOTTOM, ContentRegistry.MAGNETIC_SEPARATOR_ITEM.get(), 1)),
                List.of(stack(Port.FRONT, Items.REDSTONE, 1), stack(Port.RIGHT, Items.CALCITE, 1)),
                new ProcessStats(ProcessStats.Power.GRID_IN, WORK_J, CYCLE, 0),
                List.of(MachineRecipes.waterInput(WASH_MB)), PIPES, OUTLETS);
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        ProcessIndicators.stack(builder, INPUT, recipe.inputs().getFirst(), 40, 31);
        ProcessIndicators.retained(builder, recipe.kept().getFirst(), 42, 97, hint("purpose"));
        ProcessLayout.liquid(builder, recipe.liquids().getFirst(), bucket, "magnet.feed", 11, 32, 16, 48)
                .addRichTooltipCallback(ProcessLayout.hint(PIPES));
        for (int i = 0; i < 2; ++i)
            ProcessIndicators.stack(builder, OUTPUT, recipe.outputs().get(i), 177, 29 + 40 * i);
    }

    MagnetPlate(MachineRecipe recipe) {
        super(recipe, null, new Dial(MagnetCutaway.CX, MagnetCutaway.CY, 22));
    }

    void inspect(int water, MachinePorts.Role fault) {
        preview().settingAt(0, water < WASH_MB ? 0 : 1);
        preview().settingAt(1, fault == MachinePorts.Role.PRODUCT ? 1 : fault == MachinePorts.Role.BYPRODUCT ? 2 : 0);
        sync();
    }

    private boolean wet() { return preview().setting(0, 1) == 1; }
    private int stops() { return preview().setting(1, 0); }
    private void sync() { preview().load(!wet() || stops() != 0 ? 0 : 100, now()); }

    @Override int keyAt(double x, double y) {
        if (inside(x, y, 31, 57, 21, 20)) return 0;
        if (inside(x, y, 131, 27, 35, 22)) return 1;
        if (inside(x, y, 131, 67, 35, 22)) return 2;
        return -1;
    }

    @Override void pressKey(int key) {
        if (key == 0) preview().settingAt(0, wet() ? 0 : 1);
        else preview().settingAt(1, stops() ^ key);
        sync();
    }

    @Override Component stage(double phase) {
        return text(phase < .33 ? "magnet.feed" : phase < .77 ? "magnet.separate" : "magnet.send");
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe r) {
        MagnetCutaway.frame(g);
        CrusherGauge.socket(g, 40, 31, SILVER);
        CrusherGauge.socket(g, 42, 97, GOLD);
        CrusherGauge.socket(g, 177, 29, RED);
        CrusherGauge.socket(g, 177, 69, SILVER);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        boolean wet = wet();
        int closed = stops();
        MagnetCutaway.draw(g, stalled() ? 0 : frame.phase(), true, wet, closed);
        for (int i = 0; i < 3; i++) {
            int x = i == 0 ? 40 : 145;
            int y = i == 0 ? 68 : i == 1 ? 38 : 78;
            boolean open = i == 0 ? wet : (closed & i) == 0;
            int paint = overKey(i) ? PAPER : open ? i == 0 ? WATER : MINT : GOLD;
            g.fill(x - 6, y - 6, x + 7, y + 7, INK);
            g.fill(x - 5, y - 5, x + 6, y + 6, 0xff344e57);
            if (open) g.fill(x - 5, y - 1, x + 6, y + 2, paint);
            else g.fill(x - 1, y - 5, x + 2, y + 6, paint);
        }
        ProcessArt.text(g, WATER_COST, 24, 85, 45, wet ? WATER : GOLD);
        ProcessArt.text(g, rates().duration(), MagnetCutaway.CX, 22, 46, PAPER);
        ProcessArt.text(g, rates().power(), 90, 99, 49, GOLD);
        ProcessArt.text(g, rates().energy(), 146, 99, 50, SILVER);
        ProcessArt.text(g, stalled() ? text("magnet.hold") : RATE, 152, 53, 41, stalled() ? GOLD : MINT);
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (key == 0) tip.add(text(wet() ? "magnet.stop_water" : "magnet.open_water"));
        else if (key > 0) tip.add(text((stops() & key) != 0 ? "riffle.unjam" : "riffle.jam"));
        else if (inside(x, y, 60, 32, 101, 56)) tip.add(OUTLETS);
        else if (inside(x, y, 7, 85, 162, 33)) tip.add(PIPES);
    }
}
