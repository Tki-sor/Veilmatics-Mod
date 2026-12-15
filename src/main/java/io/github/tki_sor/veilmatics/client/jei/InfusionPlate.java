package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;

final class InfusionPlate extends ProcessPlate {
    private static final List<ServiceTag> LINKS = List.of(Route.SKYLIGHT.at(40,26),
            Route.WHEEL.at(24,26), Route.TUNED.at(8,26));
    private final boolean cell;
    InfusionPlate(MachineRecipe recipe) {
        super(recipe,new Modes("regular","fast"),new Track(66,109,72));
        cell = recipe.inputs().size() == 2;
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i=0; i<recipe.inputs().size(); i++) stack(builder,INPUT,recipe.inputs().get(i),14,56+30*i);
        for (int i=0; i<recipe.outputs().size(); i++) stack(builder,OUTPUT,recipe.outputs().get(i),174,56+30*i);
        stack(builder,CRAFTING_STATION,recipe.kept().getFirst(),142,25,text("moon.substitute"))
                .setSlotName(ProcessLayout.MODULE);
    }
    @Override List<ServiceTag> tags() { return cell ? LINKS : List.of(); }
    @Override String step(double phase) { return "rolling"; }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        int cycle = MoonCycle.steelTicks(upgraded());
        float t = frame.phase() * (cell ? MoonCycle.steelPerCellTicks(upgraded()) : cycle);
        float current = Math.max(0,t-(cell ? MoonCycle.STEP : 0))/cycle;
        float slide = current % 1f;
        int dose = cell ? Math.clamp((int) current,0,MoonCycle.CAPACITY) : 0;
        if (cell) MoonDial.cell(g, (MoonCycle.CAPACITY-dose)/(double)MoonCycle.CAPACITY,false);
        else MoonDial.orbit(g,frame.phase(),101,54,21,false);
        int x = 77 + Math.round(slide * 36);
        g.fill(x,68,x+14,74,INK);
        g.fill(x+1,69,x+13,73,slide < .52f ? SILVER : 0xFF966FC2);
        g.fill(x+2,69,x+11,70,PAPER);
        ProcessArt.text(g, rates().duration(),102,24,50,PAPER);
        if (cell) ProcessArt.text(g,Component.literal(dose + "/" + MoonCycle.CAPACITY),103,94,40,MINT);
        else ProcessArt.text(g,text("infusion.night"),101,95,129,SILVER);
        rail(g,66,109,72,frame.phase(),0xFFC8AFE8);
    }
    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings reading) {
        if (fast) tip.add(text("moon.substitute"));
        if (cell) tip.add(text("moon.cell_rate",EngineeringUnits.duration(Electrical.seconds(MoonCycle.steelTicks(fast))),reading.duration()));
        else tip.add(reading.duration());
    }
    @Override void describeProcess(ITooltipBuilder tip,double x,double y) {
        if (inside(x,y,71,40,64,35)) tip.addAll(recipe.conditions());
    }
}
