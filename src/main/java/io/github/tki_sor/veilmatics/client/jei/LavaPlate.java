package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

final class LavaPlate extends ProcessPlate {
    LavaPlate(MachineRecipe recipe) { super(recipe, null, new Track(81,104,39)); }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        ProcessLayout.liquid(builder, recipe.liquids().getFirst(), bucket, "hot", 13, 43, 14, 49);
        stack(builder, INPUT, recipe.inputs().getFirst(), 47,82);
        stack(builder, OUTPUT, recipe.outputs().getFirst(), 164,82);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float reached = frame.ramp(.18,.73);
        vessel(g,13,43,49, Math.round(49 * (1 - reached)),49,0,true);
        Transmission.Charge.through(frame.ramp(.03,.64), 63, 21).across(g,27,68,63,0,true);
        int x = 83 + Math.round(frame.ramp(.76,.96) * 50);
        if (frame.phase() > .2 && frame.phase() < .74) g.fill(99,76,103,90,GOLD);
        g.fill(x,85,x+19,99,INK);
        g.fill(x+2,87,x+17,97,0xFF405866);
        if (reached > .01) g.fill(x+3,97-Math.round(reached*10),x+16,97,0xFFEA8538);
        g.fill(x,85,x+19,87,SILVER);
        rail(g,81,104,39,frame.phase(),GOLD);
        ProcessArt.text(g,rates().duration(),145,60,40,PAPER);
        ProcessArt.text(g,Component.literal(EngineeringUnits.volume(ProcessWater.BUCKET_MB)),23,28,36,GOLD);
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (inside(x,y,85,32,35,60)) tip.addAll(recipe.conditions());
    }
}
