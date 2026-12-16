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

final class CellPowerPlate extends ProcessPlate {
    private static final List<ServiceTag> LINKS = List.of(Route.SKYLIGHT.at(9,26),Route.WHEEL.at(25,26),Route.TUNED.at(41,26));
    CellPowerPlate(MachineRecipe recipe) { super(recipe,null,new Track(66,109,72)); }
    static void slots(IRecipeLayoutBuilder builder,MachineRecipe recipe,long bucket) {
        stack(builder,INPUT,recipe.inputs().getFirst(),14,56,text("cell_power.return"));
        stack(builder,OUTPUT,recipe.outputs().getFirst(),174,56,text("cell_power.return"));
    }
    @Override List<ServiceTag> tags() { return LINKS; }
    @Override boolean regulator(double x,double y) { return inside(x,y,145,89,57,23); }
    @Override void adjust(double x,double y) { preview().load(demand(x,150,45),now()); }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame frame) {
        float p = stalled()?0:frame.phase();
        MoonDial.cell(g,1-p,true);
        electric(g,78,28,50,Component.literal(EngineeringUnits.power(Electrical.CELL_W * loadPercent()/100.0)),true);
        ProcessArt.text(g,rates().energy(),102,42,48,GOLD);
        ProcessArt.text(g,stalled()?text("steam.idle"):Component.literal(preview().clockAt(1)),102,94,56,PAPER);
        rail(g,66,109,72,p,GOLD);
        detents(g,150,99,45,loadPercent(),adjusting());
    }
    @Override void describeProcess(ITooltipBuilder tip,double x,double y) {
        if (regulator(x,y)) tip.add(text("charge.load"));
    }
}
