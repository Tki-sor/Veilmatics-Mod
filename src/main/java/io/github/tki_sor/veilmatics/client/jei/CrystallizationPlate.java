package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.CrystalRetortBlock.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.QuartzWindow;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

final class CrystallizationPlate extends ProcessPlate {
    private final boolean sealed;
    private final Component volume;

    static List<MachineRecipe> recipes() {
        return List.of(recipe(false), recipe(true));
    }

    private static MachineRecipe recipe(boolean sealed) {
        String name = sealed ? "reflux" : "open";
        return card(Machine.CRYSTALLIZING, name, "retort." + name,
                List.of(stack(Port.REAR, Items.SAND, 1), stack(Port.RIGHT, Items.AMETHYST_SHARD, 1)),
                sealed ? List.of(stack(Port.TOP, ContentRegistry.SURGE_TANK_ITEM.get(), 1)) : List.of(),
                List.of(stack(Port.FRONT, ContentRegistry.SILICA_PLATE.get(), PLATES)),
                new ProcessStats(ProcessStats.Power.GRID_IN, WORK_J, CYCLE, 0),
                List.of(MachineRecipes.waterInput(sealed ? MAKEUP_MB : ONCE_MB)),
                text("retort.grow"), text(sealed ? "retort.jacket" : "retort.vent"));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < 2; i++)
            ProcessIndicators.stack(b, RecipeIngredientRole.INPUT, recipe.inputs().get(i), 8 + i * 24, 31);
        ProcessIndicators.stack(b, RecipeIngredientRole.OUTPUT, recipe.outputs().getFirst(), 177, 56);
        ProcessLayout.liquid(b, recipe.liquids().getFirst(), bucket, "retort.inlet", 9, 62, 14, 32)
                .addRichTooltipCallback(ProcessLayout.hint(text(recipe.kept().isEmpty() ? "retort.vent" : "retort.makeup")));
        if (!recipe.kept().isEmpty())
            ProcessIndicators.retained(b, recipe.kept().getFirst(), 139, 27, text("retort.jacket"), text("retort.cool"));
    }

    CrystallizationPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(66, 109, 126));
        sealed = !recipe.kept().isEmpty();
        volume = Component.literal(sealed ? MAKEUP_MB + " mB" : "1 B");
    }

    static void background(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff192f37);
        g.fill(66, 32, 126, 98, 0xff12252d);
        g.fill(47, 36, 78, 41, INK);
        g.fill(47, 37, 78, 39, 0xffb88c58);
        g.fill(22, 81, 73, 86, INK);
        g.fill(22, 82, 73, 84, 0xff50828b);
        g.fill(122, 61, 175, 68, INK);
        g.fill(122, 63, 175, 65, 0xff47636f);
        socket(g, 8, 31, GOLD);
        socket(g, 32, 31, 0xffbda1da);
        socket(g, 177, 56, MINT);
        g.fill(6, 59, 26, 97, INK);
        g.fill(8, 61, 24, 95, 0xff345462);
        for (int i = 0; i < 5; i++) g.fill(25, 61 + 8 * i, 29, 62 + 8 * i, SILVER);
        if (!recipe.kept().isEmpty()) {
            g.fill(94, 32, 159, 37, INK);
            g.fill(95, 33, 159, 35, GOLD);
            g.fill(32, 51, 159, 56, INK);
            g.fill(32, 52, 159, 54, 0xff417d93);
            g.fill(32, 54, 37, 84, INK);
            g.fill(33, 53, 35, 84, 0xff417d93);
            g.fill(156, 32, 161, 56, INK);
            g.fill(157, 33, 159, 54, WATER);
            socket(g, 139, 27, WATER);
        }
    }

    private static void socket(GuiGraphicsExtractor g, int x, int y, int tint) {
        g.fill(x - 3, y - 3, x + 19, y + 19, INK);
        g.fill(x - 2, y - 2, x + 18, y + 18, 0xff2d454f);
        g.fill(x + 3, y + 17, x + 13, y + 18, tint);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float t = frame.phase();
        int x = 47 + Math.round(21 * Math.min(t * 5, 1));
        if (t < .2f) g.fill(x, 36, x + 3, 40, PAPER);
        if (sealed) {
            int back = 154 - Math.round(t * 117);
            g.fill(back - 3, 52, back + 3, 54, WATER);
        } else if (t > .68f) {
            int plume = Math.round(12 * (t - .68f) / .32f);
            g.fill(94 - plume / 3, 38 - plume, 97 - plume / 3, 42 - plume, 0x906fbfcb);
            g.fill(98 + plume / 3, 35 - plume, 100 + plume / 3, 38 - plume, 0x90ddecdf);
        }
        QuartzWindow.draw(g, 96, 65, .82f, t, true, MINT);
        int end = 123 + Math.round(t * 46);
        g.fill(122, 63, end, 65, MINT);
        for (int i = 0; i < 4; i++)
            g.fill(169 - i, 63 - i, 171 - i, 65 + i, t > .9f ? MINT : SILVER);
        ProcessArt.text(g, volume, 30, 105, 56, WATER);
        ProcessIndicators.electric(g, 127, 82, 40, rates().power(), false);
        ProcessArt.text(g, rates().duration(), 184, 82, 32, SILVER);
        ProcessIndicators.rail(g, 66, 109, 126, t, MINT);
    }

    @Override Component stage(double phase) {
        return text(phase < .2 ? "retort.dissolve" : phase < .68 ? "retort.crystal" : "retort.cut");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (inside(x, y, 70, 41, 51, 49)) tip.add(text("retort.grow"));
        else if (inside(x, y, 93, 21, 80, 34)) tip.add(text(sealed ? "retort.cool" : "retort.vent"));
        else if (inside(x, y, 5, 60, 61, 56)) tip.add(text(sealed ? "retort.makeup" : "retort.vent"));
    }
}
