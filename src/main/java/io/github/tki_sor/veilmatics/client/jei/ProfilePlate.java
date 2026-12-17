package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.FormedBoring.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Top cutaway of the die, synchronized with the same two funded machining passes.
final class ProfilePlate extends ProcessPlate {
    static MachineRecipe recipe(){
        return MachineRecipes.card(Machine.GEARWORK,"mill_die","profile.title",
            List.of(stack(Port.REAR,STEEL_PLATE.get(),1),stack(Port.RIGHT,IRON_PLATE.get(),2),stack(Port.LEFT,SHAFT_ITEM.get(),1)),
            List.of(stack(Port.LEFT,PRECISION_WORKS_ITEM.get(),1),stack(Port.FRONT,WORKHOLDING_BED_ITEM.get(),1),stack(Port.RIGHT,PROFILE_SPINDLE_ITEM.get(),1)),
            List.of(stack(Port.FRONT,FORMING_DIE_ITEM.get(),1)),
            new ProcessStats(ProcessStats.Power.GRID_IN,MILL_J,MILL_TICKS,0),text("profile.use"));
    }
    ProfilePlate(MachineRecipe r){super(r,null,new Track(42,104,117),MILL_TICKS);}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long v){
        for(int i=0;i<3;i++)ProcessIndicators.stack(b,INPUT,r.inputs().get(i),8,35+21*i);
        for(int i=0;i<3;i++)ProcessIndicators.stack(b,CRAFTING_STATION,r.kept().get(i),67+22*i,78,text("profile.use"));
        ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),177,52);
    }
    static void background(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,19,204,120,0xff152932);
        g.fill(42,64,161,69,0xff354e58);g.fill(47,37,54,66,0xff34545c);g.fill(51,35,134,40,0xff69848a);
        for(int i=0;i<3;i++){CrusherGauge.socket(g,8,35+21*i,SILVER);CrusherGauge.socket(g,67+22*i,78,GOLD);}
        CrusherGauge.socket(g,177,52,MINT);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        float t=f.phase();float cut=Math.clamp(t*2,0,1);int x=70+Math.round(70*cut);
        g.fill(67,54,148,64,0xffa2b5b6);g.fill(70,57,x,62,0xff29434e);
        if(t<.5f){
            g.fill(x-6,39,x+6,49,0xff64848b);g.fill(x-3,48,x+3,56,0xffbc966a);
        }else{
            int y=52+Math.round((t-.5f)*12);
            g.fill(77,y,83,y+4,0xff99aab1);g.fill(131,y,137,y+4,0xff99aab1);
            g.fill(84,61,131,64,0xff846641);
        }
        ProcessIndicators.electric(g,8,22,56,rates().power(),false);
        ProcessArt.text(g,rates().duration(),168,28,53,SILVER);
        ProcessIndicators.rail(g,42,104,117,t,MINT);
    }
    @Override Component stage(double t){return text(t<.5?"profile.cut":"profile.fit");}
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        if(ProcessIndicators.inside(x,y,42,36,119,35))tip.add(text("profile.use"));
        else if(ProcessIndicators.inside(x,y,42,99,117,15))tip.add(text("profile.energy",rates().energy()));
    }
}
