package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;

final class ResonancePlate extends ProcessPlate {
    private static final List<ServiceTag> WATER = List.of(Route.TUNED.at(26,95),Route.SKYLIGHT.at(9,95));
    private static final List<ServiceTag> CURRENT = List.of(Route.WHEEL.at(26,95),Route.SKYLIGHT.at(9,95));
    private final boolean tuned;
    ResonancePlate(MachineRecipe recipe) {
        super(recipe,null,new Track(66,109,72));
        tuned = recipe.stats().kind() == ProcessStats.Power.GRID_IN;
    }
    static void slots(IRecipeLayoutBuilder builder,MachineRecipe recipe,long bucket) {
        stack(builder,INPUT,recipe.inputs().getFirst(),14,56);
        stack(builder,OUTPUT,recipe.outputs().getFirst(),174,56);
        retained(builder,recipe.kept().getFirst(),14,25,recipe.conditions().getFirst());
    }
    @Override List<ServiceTag> tags() { return tuned ? CURRENT : WATER; }
    @Override String step(double phase) { return "moon_fill"; }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame frame) {
        int amplitude = 3 + Math.round(7*frame.pulse(tuned ? 8 : 40));
        for (int i=0;i<68;i++) {
            int offset = (int) Math.round(Math.sin((i/34.0+frame.phase()*8)*Math.TAU)*amplitude);
            int x = 68+i;
            g.fill(x,42+offset,x+1,44+offset,0xFFCEBDEE);
            g.fill(x,42-offset,x+1,43-offset,0xFF76E3CE);
        }
        MoonDial.cell(g,frame.phase(),false);
        if (tuned) {
            electric(g,78,23,48,rates().power(),false);
            ProcessArt.text(g,rates().energy(),177,94,42,GOLD);
        }
        ProcessArt.text(g,rates().duration(),104,94,48,PAPER);
        rail(g,66,109,72,frame.phase(),0xFFC8AFE8);
    }
    @Override void describeProcess(ITooltipBuilder tip,double x,double y) {
        if (inside(x,y,63,30,72,45)) tip.addAll(recipe.conditions());
    }
}
