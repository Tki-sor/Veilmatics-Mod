package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import io.github.tki_sor.veilmatics.server.AirWorks;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;

/// Two real JEI recipes for the same reusable steel shell. Energy moves through
/// the fill hose; do not draw a liquid level in a compressed-gas receiver.
final class PneumaticPlate extends ProcessPlate {
    private static final int EDGE=0xff4d6870, DECK=0xff233b45, CU=0xffbd8563, LAMP=0xffa3d3bd;
    private static final Component AIR=Component.literal(EngineeringUnits.energy(AirWorks.BOTTLE));
    private static Component say(String key,Object... args){return MachineRecipe.text("air_card."+key,args);}
    static MachineRecipe card(boolean release){
        String action=release?"decant":"fill";
        var input=release?COMPRESSED_AIR_FLASK.get():EMPTY_CANISTER.get();
        var result=release?EMPTY_CANISTER.get():COMPRESSED_AIR_FLASK.get();
        return MachineRecipes.card(Machine.POWER_GRID,"air_"+action,"air_card."+action,
            List.of(MachineRecipes.stack(Port.TOP,input,1)),
            List.of(MachineRecipes.stack(Port.LEFT,AIR_RECEIVER_ITEM.get(),1),MachineRecipes.stack(Port.BOTTOM,AIR_BOTTLE_DOCK_ITEM.get(),1)),
            List.of(MachineRecipes.stack(Port.FRONT,result,1)),ProcessStats.unpowered(20),
            say(release?"receive":"provide",AIR),say("bins"));
    }
    private static boolean decant(MachineRecipe r){return r.id().getPath().endsWith("decant");}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        ProcessIndicators.stack(b,RecipeIngredientRole.INPUT,r.inputs().getFirst(),157,31,say("in"));
        ProcessIndicators.stack(b,RecipeIngredientRole.OUTPUT,r.outputs().getFirst(),157,83,say("out"));
        retained(b,r.kept().get(0),19,89,say(decant(r)?"receive":"provide",AIR));
        retained(b,r.kept().get(1),104,89,say("bins"));
    }
    PneumaticPlate(MachineRecipe r){super(r,null,new Track(63,78,70));}
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,19,204,122,0xff132630);g.fill(7,81,125,83,EDGE);
        // A cutaway pressure vessel and a real open dock: one feed above, one front output.
        g.fill(15,34,39,77,EDGE);g.fill(11,38,43,73,EDGE);g.fill(13,39,41,72,DECK);
        g.fill(17,32,37,35,CU);g.fill(17,76,37,79,CU);g.fill(20,79,23,82,INK);g.fill(32,79,35,82,INK);
        g.fill(42,48,84,52,EDGE);g.fill(44,48,83,49,CU);g.fill(79,47,85,54,CU);
        g.fill(86,57,91,80,CU);g.fill(111,57,116,80,CU);g.fill(87,76,115,80,EDGE);
        g.fill(99,47,103,56,CU);g.fill(84,47,102,51,EDGE);
        LensPlate.notch(g,153,27,24,24,EDGE);LensPlate.notch(g,153,79,24,24,CU);
        g.fill(162,53,165,74,EDGE);g.fill(159,69,168,71,EDGE);g.fill(161,71,166,73,EDGE);
    }
    @Override Component stage(double phase){return say(decant(recipe)?"decant":"fill");}
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        boolean unload=decant(recipe);float phase=f.phase();int doseTick=Math.clamp(Math.round((phase-.16f)*90),0,60);
        // Manometer, not a percentage bar: its pointer moves by one real bottle's share of one 6 kJ vessel.
        int dp=Math.round((unload?doseTick:60-doseTick)*AirWorks.BOTTLE/(float)(AirWorks.VESSEL*3));
        g.fill(18,42,37,57,INK);g.fill(21,45,34,46,SILVER);g.fill(27,51,29,53,GOLD);
        for(int i=0;i<=5;i++){int x=27+Math.round(i*(dp-4)/5f);g.fill(x,51-i,x+2,52-i,CU);}
        for(int i=0;i<29;i+=7){int x=46+((i+(unload?59-doseTick:doseTick))%30);g.fill(x,50,x+2,51,LAMP);}
        int step=Math.clamp(Math.round(phase*20),0,20);
        int bottleY=step<4?58+4-step:step>16?58+step-16:58;
        g.fill(96,bottleY,106,bottleY+13,EDGE);g.fill(98,bottleY-3,104,bottleY,CU);g.fill(97,bottleY+1,99,bottleY+11,SILVER);
        if(unload?phase<.65:phase>.5)g.fill(100,bottleY+5,106,bottleY+7,LAMP);
        text(g,AIR,62,33,38,GOLD);text(g,say("in"),165,20,62,SILVER);text(g,say("out"),165,103,65,SILVER);
        text(g,say("gauge"),52,94,30,SILVER);
    }
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        tip.add(x<79?say(decant(recipe)?"receive":"provide",AIR):say("bins"));
    }
}
