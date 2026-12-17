package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.OpticalPolisherBlock.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.LapFace;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

final class PolishingPlate extends ProcessPlate {

    private final int batch;
    private final boolean gang;
    private final Component waterDraw;

    /// This is one legal three-bed setup, not the only frame shape or feed ratio.
    static MachineRecipe ganged() {
        int water=waterForBeds(3);
        return MachineRecipes.card(Machine.POLISHING,"gang","optics.gang",
                List.of(stack(Port.REAR,Items.GLASS,1),stack(Port.TOP,ContentRegistry.SILICA_PLATE.get(),2),
                        stack(Port.RIGHT,Items.AMETHYST_SHARD,1)),
                List.of(stack(Port.LEFT,ContentRegistry.OPTICAL_SPINDLE_ITEM.get(),2)),
                List.of(stack(Port.FRONT,ContentRegistry.LENS_BLANK.get(),blanks(CROWN)+2*blanks(QUARTZ))),
                new ProcessStats(ProcessStats.Power.GRID_IN,3*WORK_J,CYCLE,0),List.of(MachineRecipes.waterInput(water)),
                text("optics.spindles"),text("optics.water",EngineeringUnits.volume(water)));
    }


    static MachineRecipe card(int program) {
        boolean quartz = program == QUARTZ;
        String kind = quartz ? "silica" : "glass";
        return MachineRecipes.card(Machine.POLISHING, kind, "optics." + kind,
                List.of(stack(Port.REAR, quartz ? ContentRegistry.SILICA_PLATE.get() : Items.GLASS, 1),
                        stack(Port.RIGHT, Items.AMETHYST_SHARD, 1)), List.of(),
                List.of(stack(Port.FRONT, ContentRegistry.LENS_BLANK.get(), blanks(program))),
                new ProcessStats(ProcessStats.Power.GRID_IN, WORK_J, CYCLE, 0),
                List.of(MachineRecipes.waterInput(WATER_MB)),
                text("optics.feed"), text("optics.water", EngineeringUnits.volume(WATER_MB)));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        if (!recipe.kept().isEmpty()) {
            ProcessIndicators.stack(b,RecipeIngredientRole.INPUT,recipe.inputs().get(0),9,27);
            ProcessIndicators.stack(b,RecipeIngredientRole.INPUT,recipe.inputs().get(1),9,51);
            ProcessIndicators.stack(b,RecipeIngredientRole.INPUT,recipe.inputs().get(2),9,75);
            ProcessIndicators.retained(b,recipe.kept().getFirst(),165,27,text("optics.spindles"));
            ProcessIndicators.stack(b,RecipeIngredientRole.OUTPUT,recipe.outputs().getFirst(),165,72);
            ProcessLayout.liquid(b,recipe.liquids().getFirst(),bucket,"optics.coolant",36,30,10,54)
                    .addRichTooltipCallback(ProcessLayout.hint(text("optics.water",EngineeringUnits.volume(recipe.liquids().getFirst().millibuckets()))));
            return;
        }
        ProcessIndicators.stack(b, RecipeIngredientRole.INPUT, recipe.inputs().getFirst(), 40, 32);
        ProcessIndicators.stack(b, RecipeIngredientRole.INPUT, recipe.inputs().getLast(), 40, 68, text("optics.feed"));
        ProcessIndicators.stack(b, RecipeIngredientRole.OUTPUT, recipe.outputs().getFirst(), 175, 50);
        ProcessLayout.liquid(b, recipe.liquids().getFirst(), bucket, "optics.coolant", 10, 30, 14, 54)
                .addRichTooltipCallback(ProcessLayout.hint(text("optics.water", EngineeringUnits.volume(WATER_MB))));
    }

    PolishingPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(66, 109, 126));
        batch = recipe.outputs().getFirst().count();
        gang=!recipe.kept().isEmpty();
        waterDraw=Component.literal(EngineeringUnits.volume(recipe.liquids().getFirst().millibuckets()));
    }

    static void background(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff192f37);
        if (!recipe.kept().isEmpty()) {
            CrusherGauge.socket(g,9,27,SILVER); CrusherGauge.socket(g,9,51,SILVER);
            CrusherGauge.socket(g,9,75,0xffbb9be4); CrusherGauge.socket(g,165,27,SILVER);
            CrusherGauge.socket(g,165,72,MINT); g.fill(34,28,48,86,INK);
            // Two legs of the line shaft and the polished blanks' dispatch slide.
            g.fill(76,51,119,57,INK);g.fill(76,52,119,55,0xffb67a50);
            g.fill(116,51,122,82,INK);g.fill(117,51,120,82,0xffb67a50);
            g.fill(130,77,164,83,INK);g.fill(130,78,164,80,SILVER);
            return;
        }
        g.fill(54, 37, 78, 42, INK);
        g.fill(54, 38, 78, 40, SILVER);
        g.fill(54, 74, 78, 79, INK);
        g.fill(54, 75, 78, 77, 0xff9275be);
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
        CrusherGauge.socket(g, 40, 68, 0xffbb9be4);
        CrusherGauge.socket(g, 175, 50, MINT);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float t = frame.phase();
        boolean wet = t > .055f && t < .92f;
        if (gang) {
            lap(g,77,53,blanks(CROWN),t,wet); lap(g,119,53,blanks(QUARTZ),t,wet);
            lap(g,119,81,blanks(QUARTZ),t,wet);
            int edge=134+Math.round(27*t); if(edge>134)g.fill(134,78,edge,80,MINT);
            ProcessArt.text(g,waterDraw,40,94,55,WATER);
            ProcessIndicators.electric(g,70,28,60,rates().power(),false);
            ProcessArt.text(g,rates().duration(),171,96,53,SILVER);
            ProcessIndicators.rail(g,66,109,126,t,MINT);
            return;
        }
        if (wet) {
            int shift = (int) (t * 88) % 22;
            for (int lead = 19 + shift; lead <= 97; lead += 22)
                g.fill(lead, 94, lead + 3, 96, WATER);
        }
        LapFace.draw(g, 100, 58, batch, t, wet, wet ? MINT : SILVER);
        if (wet) {
            int edge = 97 + (int) (5 * Math.sin(4 * Math.PI * t));
            g.fill(edge, 75, edge + 3, 76, WATER);
        }
        int edge = 127 + Math.round(40 * t);
        if (edge > 127) g.fill(127, 57, edge, 59, MINT);
        for (int i = 0; i < 5; i++) {
            g.fill(167-i, 57-i, 169-i, 59+i, t >= .92f ? MINT : SILVER);
        }
        ProcessArt.text(g, waterDraw, 31, 105, 55, WATER);
        ProcessIndicators.electric(g, 136, 33, 56, rates().power(), false);
        ProcessArt.text(g, rates().duration(), 163, 78, 53, SILVER);
        ProcessIndicators.rail(g, 66, 109, 126, t, MINT);
    }

    private static void lap(GuiGraphicsExtractor g,int x,int y,int blanks,float t,boolean wet) {
        var pose=g.pose(); pose.pushMatrix(); pose.translate(x,y); pose.scale(.50f,.50f);
        LapFace.draw(g,0,0,blanks,t,wet,wet?MINT:SILVER); pose.popMatrix();
    }

    @Override Component stage(double phase) {
        return text(phase < .055 ? "optics.clamp" : phase < .57 ? "optics.grind" : phase < .92 ? "optics.polish" : "optics.lift");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (gang) {
            if(inside(x,y,60,40,74,56)) tip.add(text("optics.spindles"));
            else if(inside(x,y,34,28,16,66)) tip.add(text("optics.water",waterDraw));
            return;
        }
        if (inside(x, y, 73, 32, 54, 53)) tip.add(text("optics.feed"));
        else if (inside(x, y, 7, 86, 97, 15)) tip.add(text("optics.water", EngineeringUnits.volume(WATER_MB)));
    }
}
