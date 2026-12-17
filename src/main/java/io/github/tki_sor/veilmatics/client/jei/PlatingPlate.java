package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.PlatingBathBlock.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.PlatingWindow;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

final class PlatingPlate extends ProcessPlate {
    private static final Component WATER_DRAW = Component.literal(EngineeringUnits.volume(WATER_MB));

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.PLATING, "film", "plating.film",
                List.of(stack(Port.REAR, ContentRegistry.SILICA_PLATE.get(), 1),
                        stack(Port.RIGHT, Items.COPPER_NUGGET, NUGGETS)), List.of(),
                List.of(stack(Port.FRONT, ContentRegistry.ETCHED_CRYSTAL.get(), 1)),
                new ProcessStats(ProcessStats.Power.GRID_IN, WORK_J, CYCLE, 0),
                List.of(MachineRecipes.waterInput(WATER_MB)),
                text("plating.feed"), text("plating.water", EngineeringUnits.volume(WATER_MB)));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        ProcessIndicators.stack(b, RecipeIngredientRole.INPUT, recipe.inputs().getFirst(), 40, 32);
        ProcessIndicators.stack(b, RecipeIngredientRole.INPUT, recipe.inputs().getLast(), 40, 68, text("plating.feed"));
        ProcessIndicators.stack(b, RecipeIngredientRole.OUTPUT, recipe.outputs().getFirst(), 175, 50);
        ProcessLayout.liquid(b, recipe.liquids().getFirst(), bucket, "plating.inlet", 10, 30, 14, 54)
                .addRichTooltipCallback(ProcessLayout.hint(text("plating.water", EngineeringUnits.volume(WATER_MB))));
    }

    PlatingPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(66, 109, 126));
    }

    static void background(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff192f37);
        g.fill(54, 37, 78, 42, INK);
        g.fill(54, 38, 78, 40, SILVER);
        g.fill(54, 74, 78, 79, INK);
        g.fill(54, 75, 78, 77, 0xffcc8757);
        g.fill(14, 80, 20, 98, INK);
        g.fill(14, 92, 103, 98, INK);
        g.fill(97, 80, 103, 98, INK);
        g.fill(16, 80, 18, 96, 0xff4889a1);
        g.fill(16, 94, 101, 96, 0xff4889a1);
        g.fill(99, 80, 101, 96, 0xff4889a1);
        g.fill(7, 27, 27, 87, INK);
        g.fill(9, 29, 25, 85, 0xff2c4956);
        for (int y = 30; y <= 84; y += 9) g.fill(24, y, y == 57 ? 32 : 28, y+1, y == 57 ? WATER : SILVER);
        g.fill(124, 54, 174, 62, INK);
        g.fill(124, 57, 166, 59, 0xff42606d);
        CrusherGauge.socket(g, 40, 32, SILVER);
        CrusherGauge.socket(g, 40, 68, GOLD);
        CrusherGauge.socket(g, 175, 50, MINT);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float t = frame.phase();
        if (t < .35f) {
            int lead = 18 + Math.round(80 * t / .35f);
            g.fill(lead, 94, lead+3, 96, WATER);
        }
        PlatingWindow.draw(g, 100, 58, t, 1, true, MINT);
        int edge = 127 + Math.round(40 * t);
        if (edge > 127) g.fill(127, 57, edge, 59, MINT);
        for (int i = 0; i < 5; i++) {
            g.fill(167-i, 57-i, 169-i, 59+i, t >= .92f ? MINT : SILVER);
        }
        ProcessArt.text(g, WATER_DRAW, 31, 105, 55, WATER);
        ProcessIndicators.electric(g, 136, 33, 56, rates().power(), false);
        ProcessArt.text(g, rates().duration(), 163, 78, 53, SILVER);
        ProcessIndicators.rail(g, 66, 109, 126, t, MINT);
    }

    @Override Component stage(double phase) {
        return text(phase < .34 ? "plating.dip" : phase < .59 ? "plating.deposit" : "plating.lift");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (inside(x, y, 73, 32, 54, 53)) tip.add(text("plating.feed"));
        else if (inside(x, y, 7, 86, 97, 15)) tip.add(text("plating.water", EngineeringUnits.volume(WATER_MB)));
    }
}
