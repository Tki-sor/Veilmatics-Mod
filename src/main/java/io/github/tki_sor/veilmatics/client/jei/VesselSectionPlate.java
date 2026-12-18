package io.github.tki_sor.veilmatics.client.jei;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.PressureRoomPreview;
import io.github.tki_sor.veilmatics.server.PressureRoomPlan;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
final class VesselSectionPlate extends ProcessPlate{
    static MachineRecipe recipe(boolean big){var room=PressureRoomPlan.make(big);return card(MachineRecipe.Machine.POWER_GRID,
        big?"sectional_pressure":"compact_pressure",big?"vessel.split":"vessel.simple",List.of(stack(TOP,COMPRESSED_AIR_FLASK.get(),1)),
        List.of(stack(REAR,PRESSURE_SHELL_ITEM.get(),room.plates()),stack(LEFT,PRESSURE_MANWAY_ITEM.get(),room.hatches()),stack(BOTTOM,AIR_BOTTLE_DOCK_ITEM.get(),1)),
        List.of(stack(FRONT,EMPTY_CANISTER.get(),1)),ProcessStats.unpowered(20),text("vessel.rule"),text("vessel.feed"));}
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){g.fill(0,16,204,122,INK);g.fill(24,18,181,81,0xff1c3039);}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        ProcessIndicators.stack(b,INPUT,r.inputs().getFirst(),3,40);ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),184,40);
        ProcessIndicators.retained(b,r.kept().get(0),7,99,text("vessel.rule"));
        ProcessIndicators.retained(b,r.kept().get(1),30,99,text("vessel.feed"));
        ProcessIndicators.retained(b,r.kept().get(2),53,99,text("vessel.dock"));
    }
    private final PressureRoomPreview view;
    VesselSectionPlate(MachineRecipe r){super(r,null,new Track(35,87,133));view=new PressureRoomPreview(r.id().getPath().endsWith("/sectional_pressure"),true);}
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){view.panel(g,24,18,157,62);var room=view.room();
        ProcessIndicators.rail(g,35,86,133,f.phase(),MINT);
        io.github.tki_sor.veilmatics.client.process.ProcessArt.text(g,text("vessel.count",room.cells(),EngineeringUnits.energy(room.capacity())),134,101,111,GOLD);}
    @Override Component stage(double p){return text(p<.48?"vessel.receive":"vessel.return");}
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){var r=view.room();
        tip.add(text("vessel.bays",r.compartments(),r.hatches()));tip.add(text("vessel.rule"));tip.add(text("vessel.feed"));}
}
