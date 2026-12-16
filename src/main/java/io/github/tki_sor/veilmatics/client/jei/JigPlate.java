package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.JigTableEntity.STEP;
import static io.github.tki_sor.veilmatics.server.JigTableEntity.STEP_J;
import static io.github.tki_sor.veilmatics.server.JigTableEntity.WORK_J;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;
import static mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;

/// A clipped order remains a receipt, not a recipe input. Every new
/// ticket starts with the previous shelf and the untouched press slide.
final class JigPlate extends ProcessPlate {
    private static final String[] STATIONS = {"die", "arm", "power", "docket"};
    private static final Identifier JIG = texture("die_table");
    private static final int FACE = 0xFF273D43, OXIDE = 0xFF226655, BROWN = 0xFF92482C;
    private static final int MINUS = 0, PLUS = 1, STOCK = 2, SLIDE = 3, NEXT = 4;
    private static final int PARTS = 8;
    private static final Component OFF = Component.literal(EngineeringUnits.power(0));
    private static final Component REUSE = text("die.reuse"), RESET = text("die.reset");
    private static final Component SHELF = text("die.shelf"), EXTRA = text("die.slide");
    private static final Component TITLE = text("die.target"), REPEAT = text("die.next");

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "die_table", "die.title",
                List.of(stack(Port.LEFT, Items.COPPER_INGOT, 1), stack(Port.TOP, Items.GLASS, 1),
                        stack(Port.RIGHT, Items.COPPER_INGOT, 1), stack(Port.BOTTOM, IRON_PLATE.get(), 1)),
                List.of(stack(Port.FRONT, JIG_TABLE_ITEM.get(), 1), stack(Port.LEFT, PICKER_ARM_ITEM.get(), 1),
                        stack(Port.BOTTOM, POWER_CABLE_ITEM.get(), 1), stack(Port.TOP, SITE_DOCKET.get(), 1)),
                List.of(stack(Port.FRONT, FLUID_PIPE_ITEM.get(), PARTS)),
                new ProcessStats(ProcessStats.Power.GRID_IN, WORK_J, STEP * WORK_J / STEP_J, 0),
                text("die.learn"), text("die.live"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < STATIONS.length; i++)
            builder.addSlot(CRAFTING_STATION, 4 + 20 * i, 23).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("die." + STATIONS[i])));
        for (int i = 0; i < recipe.inputs().size(); i++)
            builder.addSlot(INPUT, i == 3 ? 26 : 6 + i * 20, i == 3 ? 67 : 47)
                    .addItemStacks(recipe.inputs().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("die.live")));
        builder.addSlot(OUTPUT, 89, 78).addItemStacks(recipe.outputs().getFirst().displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(text("die.learn")));
    }

    JigPlate(MachineRecipe recipe) { super(recipe, null, new Track(8, 116, 188)); }

    private int goal() { return preview().setting(0, 13); }
    private int initial() { return preview().setting(1, 3); }
    private int ready() { return preview().setting(2, 0); }
    private int need() { return Math.max(0, goal() - initial()); }
    private int runs() { return Math.ceilDiv(Math.max(0, need() - ready()), PARTS); }
    private int rest() { return ready() + PARTS * runs() - need(); }

    @Override int keyAt(double x, double y) {
        if (x < 134 || x >= 199) return -1;
        if (y >= 35 && y < 50) return x < 150 ? MINUS : x >= 183 ? PLUS : -1;
        if (y >= 53 && y < 66) return STOCK;
        if (y >= 66 && y < 79) return SLIDE;
        if (y >= 91 && y < 105) return NEXT;
        return -1;
    }

    @Override void pressKey(int key) {
        var player = preview();
        switch (key) {
            case MINUS, PLUS -> player.settingAt(0, Math.clamp(goal() + (key == PLUS ? 1 : -1), 1, 64));
            case STOCK -> player.settingAt(1, (initial() + 1) % 65);
            case SLIDE -> player.settingAt(2, (ready() + 1) % PARTS);
            case NEXT -> {
                int prior = goal(), spare = rest();
                if (prior == 64) {
                    for (int i = 0; i <= 2; i++) player.settingAt(i, -1);
                } else {
                    player.settingAt(1, Math.max(prior, initial()));
                    player.settingAt(2, spare);
                    player.settingAt(0, Math.min(64, prior + PARTS / 2));
                }
            }
            default -> { return; }
        }
        player.seek(0, now());
        if (player.paused()) player.togglePause(now());
    }

    @Override Component stage(double phase) {
        if (need() == 0) return text("die.satisfied");
        if (runs() == 0) return text("die.dispatch", need());
        return text("die.stroke", runs(), EngineeringUnits.energy((long) runs() * WORK_J));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        switch (keyAt(x, y)) {
            case MINUS, PLUS -> tip.add(text("die.goal", goal()));
            case STOCK -> tip.add(text("die.opening", initial()));
            case SLIDE -> tip.add(text("die.balance", ready()));
            case NEXT -> tip.add(goal() == 64 ? RESET : text("die.continue", Math.min(64, goal() + PARTS / 2)));
            default -> {
                if (x < 66) {
                    tip.add(text("die.learn"));
                    tip.add(text("die.live"));
                    return;
                }
                tip.add(text("die.motor", rates().duration(), rates().energy()));
            }
        }
        tip.add(text("die.summary", need(), runs(), rest()));
        tip.add(text("die.excludes"));
    }

    private static void trim(GuiGraphicsExtractor g, int u, int v, int w, int h, int color) {
        g.fill(u, v, u + w, v + 1, color);
        g.fill(u, v + h - 1, u + w, v + h, color);
        g.fill(u, v + 1, u + 1, v + h - 1, color);
        g.fill(u + w - 1, v + 1, u + w, v + h - 1, color);
    }

    private void row(GuiGraphicsExtractor g, Component label, int y, int key, int start, int finish) {
        if (overKey(key)) g.fill(134, y - 2, 198, y + 10, 0xFFDBCA9F);
        ProcessArt.text(g, label, 145, y, 21, FACE);
        ProcessArt.text(g, Component.literal(Integer.toString(start)), 164, y, 14, BROWN);
        g.fill(173, y + 3, 179, y + 4, BROWN);
        g.fill(176, y + 2, 178, y + 5, BROWN);
        ProcessArt.text(g, Component.literal(Integer.toString(finish)), 189, y, 16, OXIDE);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        g.blit(GuiPipeline.TEXTURED, JIG, 0, 0, 0, 0, 204, 122, 204, 122);
        boolean on = runs() != 0;
        ProcessArt.text(g, on ? rates().power() : OFF, 106, 21, 33, GOLD);
        ProcessArt.text(g, on ? rates().duration() : REUSE, 106, 31, 33, SILVER);
        float cycle = on ? frame.phase() : 0;
        // The flywheel charges in four instalments; an idle motor does not
        // cycle merely because the slide has enough left to fulfil this bill.
        int work = Math.min(4, (int) (4 * cycle) + (on ? 1 : 0));
        for (int i = 0; i < work; i++) {
            g.fill(77 + 10 * i, 45, 86 + 10 * i, 47, i == 3 ? MINT : GOLD);
            g.fill(71, 85 - 9 * i, 73, 92 - 9 * i, i == 3 ? MINT : GOLD);
        }
        float lift = Math.min(cycle * 1.28F, (1 - cycle) * 4.57F);
        int y = 53 + Math.round(14 * lift * lift);
        g.fill(90, 50, 105, y + 1, 0xFF223C4B);
        g.fill(92, 50, 103, y + 1, 0xFF4F7385);
        g.fill(94, 50, 97, y + 1, SILVER);
        g.fill(79, y, 116, y + 8, INK);
        g.fill(79, y, 116, y + 1, GOLD);
        g.fill(80, y + 1, 115, y + 4, 0xFFAF6442);
        g.fill(87, y + 4, 108, y + 7, 0xFF6E818E);
        g.fill(82, y + 1, 84, y + 3, INK);
        g.fill(111, y + 1, 113, y + 3, INK);
        if (cycle > .73F && cycle < .83F) g.fill(86, 75, 109, 77, MINT);
        ProcessArt.text(g, text("die.runs", runs()), 97, 100, 38, on ? GOLD : MINT);

        ProcessArt.text(g, TITLE, 166, 25, 55, FACE);
        ProcessArt.text(g, Component.literal(Integer.toString(goal())), 166, 39, 32, FACE);
        if (overKey(MINUS)) trim(g, 135, 36, 13, 13, BROWN);
        if (overKey(PLUS)) trim(g, 185, 36, 13, 13, BROWN);
        row(g, SHELF, 55, STOCK, initial(), initial() + need());
        row(g, EXTRA, 68, SLIDE, ready(), rest());
        ProcessArt.text(g, Component.literal(EngineeringUnits.energy((long) runs() * WORK_J)), 166, 81, 60, OXIDE);
        if (overKey(NEXT)) g.fill(135, 92, 197, 103, OXIDE);
        ProcessArt.text(g, goal() == 64 ? RESET : REPEAT, 166, 94, 57, PAPER);

        int tick = 8 + Math.round(188 * frame.phase());
        if (tick > 8) g.fill(8, 115, tick, 117, on ? GOLD : SILVER);
        g.fill(tick - 1, 112, tick + 2, 119, PAPER);
    }
}
