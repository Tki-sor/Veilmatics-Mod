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

/// A section through the clamp, not a second hardcoded structure recipe.
final class BoringPlate extends ProcessPlate {
    static MachineRecipe recipe(){
        return MachineRecipes.card(Machine.GEARWORK,"bore_liner","boring.title",
            List.of(stack(Port.REAR,IRON_BLANK.get(),1),stack(Port.TOP,COPPER_STRIP.get(),1)),
            List.of(stack(Port.LEFT,PRECISION_WORKS_ITEM.get(),1),stack(Port.FRONT,WORKHOLDING_BED_ITEM.get(),1),stack(Port.RIGHT,BORING_SLIDE_ITEM.get(),1)),
            List.of(stack(Port.FRONT,PRECISION_BEARING.get(),1)),
            new ProcessStats(ProcessStats.Power.GRID_IN,WORK_J,CYCLE,0),text("boring.pair"));
    }
    BoringPlate(MachineRecipe record){super(record,null,new Track(41,103,121),CYCLE);}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        ProcessIndicators.stack(b,INPUT,r.inputs().get(0),10,39);
        ProcessIndicators.stack(b,INPUT,r.inputs().get(1),10,66);
        ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),177,50);
        for(int i=0;i<r.kept().size();i++)ProcessIndicators.stack(b,CRAFTING_STATION,r.kept().get(i),66+22*i,76,text("boring.pair"));
    }
    static void background(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,19,204,120,0xff152932);
        g.fill(38,60,168,65,0xff263d49);g.fill(44,49,50,60,0xff5a7881);g.fill(153,49,159,60,0xff5a7881);
        g.fill(52,34,60,57,0xff344f5b);g.fill(60,34,86,38,0xff56757a);
        for(int i=0;i<3;i++)CrusherGauge.socket(g,66+22*i,76,GOLD);
        CrusherGauge.socket(g,10,39,SILVER);CrusherGauge.socket(g,10,66,GOLD);CrusherGauge.socket(g,177,50,MINT);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        float t=f.phase(),cut=Math.min(1,t*1.5f);boolean liner=t>=BORE_J/(float)WORK_J;
        // First the drill advances into the iron bore. Only then is the
        // copper sleeve pressed home. The cut can be scrubbed either way.
        g.fill(91,41,127,60,0xff96aeb1);
        g.fill(91,46,91+Math.round(36*cut),54,0xff172c35);
        if(!liner){
            int nose=89+Math.round(34*cut);
            g.fill(56,45,nose,54,0xff729099);
            g.fill(65,47,nose+3,51,0xffd8b487);
        }else{
            float ins=Math.min(1,(t-2f/3)*3);
            int left=64+Math.round(30*ins);
            g.fill(left,46,left+30,48,0xffd89c69);g.fill(left,52,left+30,54,0xffa3724e);
            g.fill(55,47,left,53,0xff577a83);
        }
        ProcessIndicators.electric(g,8,22,54,rates().power(),false);
        ProcessArt.text(g,rates().duration(),169,28,53,SILVER);
        ProcessIndicators.rail(g,41,103,121,t,MINT);
        g.fill(120,101,121,107,GOLD);
    }
    @Override Component stage(double t){return text(t<BORE_J/(double)WORK_J?"boring.cut":"boring.lining");}
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        if(ProcessIndicators.inside(x,y,41,33,124,32))tip.add(text("boring.order"));
        else if(ProcessIndicators.inside(x,y,41,96,121,16))tip.add(text("boring.energy",rates().energy()));
    }
}
