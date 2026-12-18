package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.*;
import java.util.*;
import mezz.jei.api.gui.builder.*;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;

/// Each JEI listing is a distinct real energy bill; the hinged test shutter
/// shows why an opaque block over one bed can leave the other bays running.
final class NurseryPlate extends ProcessPlate {
    private static final String K="greenhouse.";
    private static final int STEPS=3,WATER=STEPS*ReedTerrace.WATER,RETURN=STEPS*NurseryRoof.RETURN_MB,J=STEPS*NurseryRoof.LIGHT_J;
    static MachineRecipe card(boolean night){
        var installed=new ArrayList<MachineRecipe.Stack>();
        installed.add(stack(REAR,TERRACE_HEADGATE_ITEM.get(),1));installed.add(stack(BOTTOM,REED_TERRACE_ITEM.get(),1));
        installed.add(stack(TOP,NURSERY_GLAZING_ITEM.get(),1));installed.add(stack(RIGHT,CONDENSATE_GUTTER_ITEM.get(),1));
        if(night)installed.add(stack(LEFT,NURSERY_LAMP_ITEM.get(),1));installed.add(stack(BOTTOM,Items.SUGAR_CANE,1));
        return MachineRecipes.card(MachineRecipe.Machine.FORESTRY,night?"nursery_night":"nursery_day",K+(night?"night":"day"),List.of(),List.copyOf(installed),
                List.of(stack(FRONT,Items.SUGAR_CANE,ReedTerrace.YIELD)),night?new ProcessStats(ProcessStats.Power.GRID_IN,J,STEPS*ReedTerrace.BEAT,0):ProcessStats.unpowered(STEPS*ReedTerrace.BEAT),
                List.of(waterInput(WATER),new MachineRecipe.Liquid(RecipeIngredientRole.OUTPUT,Fluids.WATER,RETURN)),
                text(K+"bill",WATER,RETURN),text(K+(night?"power":"sun"),night?J:0));
    }
    static boolean night(MachineRecipe r){return r.id().getPath().endsWith("night");}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        for(int i=0;i<r.kept().size();i++)ProcessIndicators.retained(b,r.kept().get(i),8+27*i,101,text(K+"retained"));
        ProcessIndicators.stack(b,RecipeIngredientRole.OUTPUT,r.outputs().getFirst(),179,69,text("field.root"));
        ProcessLayout.liquid(b,r.liquids().getFirst(),bucket,"crop_feed",9,39,11,38).addRichTooltipCallback(ProcessLayout.hint(text(K+"feed",WATER)));
        ProcessLayout.liquid(b,r.liquids().get(1),bucket,"roof_return",182,34,10,25).addRichTooltipCallback(ProcessLayout.hint(text(K+"catch",RETURN)));
    }
    private final boolean night;
    NurseryPlate(MachineRecipe r){super(r,null,new Track(38,94,130));night=night(r);}
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(2,21,201,91,night(r)?0xff13242d:0xff263b3e);
        // Fixed framework, the seed bed and a glass pitch draining to the right.
        g.fill(34,39,37,75,0xff736651);g.fill(153,39,156,75,0xff736651);
        for(int i=0;i<5;i++){int x=34+24*i;int y=31+i;
            g.fill(x,y,x+24,y+1,0xffa5bcb2);g.fill(x,y+1,x+24,y+3,0xff476975);g.fill(x,y+3,x+1,y+5,0xff98795a);}
        g.fill(36,74,155,80,0xff413e31);g.fill(36,74,155,75,0xff8e7c56);
        g.fill(151,36,169,39,0xff907556);g.fill(165,38,168,54,0xff645842);g.fill(165,52,179,55,0xff807154);
        g.fill(25,80,155,82,0xff3c5f69);g.fill(23,79,155,80,0xff759996);
    }
    private boolean blocked(){return preview().setting(0,0)!=0;}
    @Override int keyAt(double x,double y){return x>=52&&x<=148&&y>=44&&y<=57?0:-1;}
    @Override void pressKey(int k){if(k==0)preview().settingAt(0,blocked()?0:1);}
    private static void stalk(GuiGraphicsExtractor g,int x,int h){
        g.fill(x,73-h,x+3,74,0xff98ac79);g.fill(x+2,73-h,x+3,74,0xff69875d);
        for(int i=4;i<h;i+=5)g.fill(x,73-i,x+3,74-i,0xffc3cc9b);
        if(h>=10){g.fill(x-3,69-h+6,x,70-h+6,0xff7d9e6c);g.fill(x+2,75-h+3,x+5,76-h+3,0xffa2b97d);}
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        boolean shut=blocked();float p=f.phase();
        if(night){g.fill(34,37,54,42,0xff635c51);g.fill(39,41,53,43,shut?0xff576367:0xffedbf79);}
        else{g.fill(24,24,28,28,0xffddc491);g.fill(25,23,27,29,0xffddc491);}
        g.fill(52,44,146,56,shut?0xff414640:0xff283b3c);
        ProcessArt.text(g,text(K+(shut?"closed":"open")),99,46,88,shut?0xffd2a773:0xffacc8be);
        if(!shut){int x=Math.min(151,38+(int)(p*117));g.fill(x,80,x+4,81,MINT);
            float q=p%0.33f/.33f;int dropY=38+(int)(q*14);g.fill(166,dropY,168,dropY+2,0xff9dbab0);}
        for(int i=0;i<4;i++)stalk(g,55+i*23,shut?4:5+(int)(11*Math.clamp(p*1.13f-i*.035f,0,1)));
        ProcessArt.text(g,text(K+(night?"power":"sun"),night?J:0),104,22,100,SILVER);
        ProcessIndicators.rail(g,38,94,130,shut?0:p,shut?0xff65716c:MINT);
    }
    @Override Component stage(double phase){return text(K+(blocked()?"shade":"work"));}
    @Override Component inspectionLabel(double phase){return stage(phase);}
    @Override void describePosition(ITooltipBuilder t,double p){t.add(stage(p));t.add(text(K+"bill",WATER,RETURN));}
    @Override void describeProcess(ITooltipBuilder t,double x,double y){if(keyAt(x,y)==0)t.add(text(K+"toggle"));else t.add(text(K+"bill",WATER,RETURN));}
}
