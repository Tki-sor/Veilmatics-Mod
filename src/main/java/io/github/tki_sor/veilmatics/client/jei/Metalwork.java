package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;
import static mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;

final class Metalwork {
    private static final Identifier ATLAS = texture("metallurgy");
    private static final int SIZE = 256;

    private Metalwork() {}

    static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int width, int height) {
        g.blit(GuiPipeline.TEXTURED, ATLAS, x, y, u, v, width, height, SIZE, SIZE);
    }

    static void materials(IRecipeLayoutBuilder builder, MachineRecipe recipe) {
        builder.addSlot(INPUT, 9, 63).addItemStacks(recipe.inputs().getFirst().displayStacks());
        builder.addSlot(OUTPUT, 179, 63).addItemStacks(recipe.outputs().getFirst().displayStacks());
    }

    static void blank(GuiGraphicsExtractor g, int x, int shape) {
        part(g, x - 15, 66, 34 + 32 * shape, 120, 30, 11);
    }

    static void clock(GuiGraphicsExtractor g, int cx, double phase) {
        for (int mark = 0; mark <= 48 * phase; mark++) {
            double radians = Math.TAU * mark / 48;
            int x = cx + (int) Math.round(13 * Math.sin(radians));
            int y = 41 - (int) Math.round(13 * Math.cos(radians));
            g.fill(x, y, x + 2, y + 2, MINT);
        }
        double radians = Math.TAU * phase;
        for (int radius = 2; radius < 12; radius++) {
            int x = cx + (int) Math.round(radius * Math.sin(radians));
            int y = 41 - (int) Math.round(radius * Math.cos(radians));
            g.fill(x, y, x + 1, y + 1, GOLD);
        }
    }
}
