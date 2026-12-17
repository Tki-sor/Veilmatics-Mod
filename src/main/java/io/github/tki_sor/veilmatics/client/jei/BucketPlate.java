package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.BucketDockBlock.*;

import net.minecraft.world.level.material.Fluids;
import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.BucketFace;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Empty and loaded buckets are genuine JEI products. Reversing the station
/// moves the fluid slot to the other side, not the direction of item travel.
final class BucketPlate extends ProcessPlate {
    private final boolean fill, bulk;
    private final Component volume;

    static MachineRecipe card(boolean fill, boolean bulk) {
        int program = (fill ? FILL : POUR) | (bulk ? CANISTER : 0);
        String job = (bulk ? "canister_" : "") + (fill ? "fill" : "pour");
        var water = new MachineRecipe.Liquid(fill ? RecipeIngredientRole.INPUT : RecipeIngredientRole.OUTPUT,
                Fluids.WATER, volumeMb(program));
        return MachineRecipes.card(Machine.WATER_EXCHANGE, job, "bucket." + job,
                List.of(stack(Port.REAR, vessel(program, !fill), 1)), List.of(),
                List.of(stack(Port.FRONT, vessel(program, fill), 1)),
                new ProcessStats(ProcessStats.Power.GRID_IN, workJ(program), cycleTicks(program), 0),
                List.of(water), text("bucket." + job + ".hose"), text(bulk ? "bucket.bulk" : "bucket.circuit"));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        boolean fill = fills(recipe);
        ProcessIndicators.stack(b, RecipeIngredientRole.INPUT, recipe.inputs().getFirst(), fill ? 43 : 14, 49);
        ProcessIndicators.stack(b, RecipeIngredientRole.OUTPUT, recipe.outputs().getFirst(), fill ? 174 : 145, 49);
        var tip = text(hose(fill, recipe.liquids().getFirst().millibuckets() > WATER_MB));
        ProcessLayout.liquid(b, recipe.liquids().getFirst(), bucket, "bucket.line", fill ? 10 : 178, 30, 16, 54)
                .addRichTooltipCallback(ProcessLayout.hint(tip));
    }

    private static String hose(boolean fill, boolean bulk) {
        return "bucket." + (bulk ? "canister_" : "") + (fill ? "fill.hose" : "pour.hose");
    }

    private static boolean fills(MachineRecipe recipe) {
        return recipe.liquids().getFirst().role() == RecipeIngredientRole.INPUT;
    }

    BucketPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(64, 109, 129));
        fill = fills(recipe);
        int capacity = recipe.liquids().getFirst().millibuckets();
        volume = Component.literal(EngineeringUnits.volume(capacity));
        bulk = capacity > WATER_MB;
    }

    static void background(GuiGraphicsExtractor g, MachineRecipe recipe) {
        boolean fill = fills(recipe);
        int x = fill ? 10 : 178, inlet = fill ? 43 : 14, exit = fill ? 174 : 145;
        g.fill(0,19,204,122,0xff192f37);
        g.fill(x-3,27,x+19,87,INK);
        g.fill(x-1,29,x+17,85,0xff264759);
        for (int y=30; y<=84; y+=9) {
            int len = y==57 ? 7 : 4;
            int l=fill ? x+16 : x-len;
            g.fill(l,y,l+len,y+1,y==57 ? WATER : SILVER);
        }
        // A high supply line enters the overhead tap. The lower route
        // collects the drain and ends at the output tank.
        if (fill) {
            g.fill(26,34,84,40,INK);
            g.fill(26,36,84,38,0xff4786a1);
        } else {
            g.fill(118,70,124,91,INK);
            g.fill(118,85,183,91,INK);
            g.fill(177,81,183,91,INK);
            g.fill(120,70,122,89,0xff4786a1);
            g.fill(120,87,181,89,0xff4786a1);
            g.fill(179,83,181,89,0xff4786a1);
        }
        g.fill(inlet+16,53,exit,61,INK);
        g.fill(inlet+16,56,exit,58,0xff45616a);
        CrusherGauge.socket(g,inlet,49,SILVER);
        CrusherGauge.socket(g,exit,49,MINT);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float t=frame.phase();
        int exit=fill?174:145;
        int start=fill?60:31;
        if (t>.26f && t<.71f) {
            int n=(int)(t*104)%19;
            int y=fill?36:87;
            for (int x=(fill?26:122)+n; x+4<(fill?84:179); x+=19)
                g.fill(x,y,x+4,y+2,WATER);
        }
        int x1=start+Math.round((75-start)*Math.min(1,t*4));
        if (x1>start) g.fill(start,56,x1,58,GOLD);
        int x2=129+Math.round((exit-134)*Math.clamp((t-.71f)/.26f,0,1));
        if (x2>129) g.fill(129,56,x2,58,MINT);
        for (int i=0;i<4;i++)
            g.fill(exit-4-i,56-i,exit-2-i,58+i,t>=.95f?MINT:SILVER);
        BucketFace.draw(g,102,56,fill,t,true,MINT,bulk);
        ProcessArt.text(g,volume,fill?22:182,93,41,WATER);
        ProcessIndicators.electric(g,fill?135:12,31,53,rates().power(),false);
        ProcessArt.text(g,rates().duration(),fill?166:37,76,47,SILVER);
        ProcessIndicators.rail(g,64,109,129,t,MINT);
    }

    @Override Component stage(double t) {
        if (bulk) return text(t < .25 ? "bucket.canister_in" : t < .76
                ? (fill ? "bucket.canister_fill" : "bucket.canister_pour") : "bucket.canister_out");
        return text(t<.25?"bucket.receive":t<.76?(fill?"bucket.fill":"bucket.pour"):"bucket.return");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (inside(x,y,74,31,57,49)) tip.add(text(bulk ? "bucket.bulk" : "bucket.circuit"));
        else if (fill && inside(x,y,26,29,57,15)) tip.add(text(hose(true,bulk)));
        else if (!fill && inside(x,y,117,80,68,13)) tip.add(text(hose(false,bulk)));
    }
}
