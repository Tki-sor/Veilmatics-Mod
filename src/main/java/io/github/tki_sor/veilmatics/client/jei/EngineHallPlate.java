package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.client.EngineHallPreview;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.CrankTravel;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// A working engine layout is retained tooling, not a list of fuel
/// ingredients. Mechanical demand fixes the quantity of paid steam work.
final class EngineHallPlate extends ProcessPlate {
    static MachineRecipe recipe(boolean large){
        return card(MachineRecipe.Machine.STEAM_POWER,large?"engine_hall":"engine_house",
                large?"engine_hall.three":"engine_hall.one",List.of(),
                List.of(stack(BOTTOM,ENGINE_MAIN_BEARING_ITEM.get(),1),stack(BOTTOM,ENGINE_CRANK_THROW_ITEM.get(),large?2:1),
                        stack(BOTTOM,CROSSHEAD_GUIDE_ITEM.get(),large?5:1),stack(TOP,POWER_CYLINDER_ITEM.get(),large?3:1),
                        stack(REAR,ENGINE_STEAM_CHEST_ITEM.get(),1),stack(RIGHT,ENGINE_EXHAUST_HOOD_ITEM.get(),1),
                        stack(FRONT,ENGINE_OUTPUT_BEARING_ITEM.get(),large?2:1)),
                List.of(),ProcessStats.unpowered(90),text("engine_hall.join"),text("engine_hall.demand"));
    }

    private final EngineHallPreview exhibit;
    EngineHallPlate(MachineRecipe recipe){
        super(recipe,null,new Track(22,87,107));
        exhibit=new EngineHallPreview(recipe.id().getPath().endsWith("/engine_hall"));
    }

    static void slots(IRecipeLayoutBuilder b,MachineRecipe card,long bucket){
        for(int i=0;i<card.kept().size();i++) ProcessIndicators.retained(b,card.kept().get(i),
                9+i*26,101,text("engine_hall.part"));
    }

    static void paint(GuiGraphicsExtractor g,MachineRecipe card){
        g.fill(0,0,204,122,INK);
        g.fill(7,18,143,84,0xff182e38);
        g.fill(144,18,197,83,0xff203940);
        for(int x=12;x<=138;x+=16)g.fill(x,23,x+1,79,0xff1e363f);
        g.fill(147,61,193,62,0xff445d63);
    }

    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        exhibit.drawPanel(g,8,18,134,66,f.phase()*2);
        ProcessArt.text(g,text("engine_hall.cylinders",exhibit.cylinders()),171,24,52,PAPER);
        ProcessArt.text(g,text("engine_hall.teeth",exhibit.perWindow()),171,42,52,MINT);
        ProcessArt.text(g,Component.literal(EngineeringUnits.energy(CrankTravel.TOOTH_J)),171,68,48,GOLD);
        ProcessIndicators.rail(g,22,88,107,f.phase(),MINT);
    }

    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        if(x<145){
            tip.add(text("engine_hall.join"));
            tip.add(text("engine_hall.demand"));
        }else{
            tip.add(text("engine_hall.single_load",exhibit.singleLoad()));
            tip.add(text("engine_hall.tooth_cost",EngineeringUnits.energy(CrankTravel.TOOTH_J)));
            tip.add(text("engine_hall.wet_steam"));
        }
    }
}
