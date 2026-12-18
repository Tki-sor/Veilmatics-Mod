package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.waterInput;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.KelpFarm;
import java.util.*;
import mezz.jei.api.gui.builder.*;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// Two bills for the same physical raft. A planted root is retained in both;
/// unlike the landlocked installation, ocean growth needs no pumped water.
final class KelpLinePlate extends ProcessPlate {
    private static final String K="kelp_farm.";
    private static final int STAGES=KelpFarm.GROWTH.getPossibleValues().getLast()-1;
    private static final int WATER=STAGES*KelpFarm.WATER;
    private final boolean inland;

    static MachineRecipe card(boolean inland){
        var kept=new ArrayList<MachineRecipe.Stack>();
        kept.add(stack(REAR,KELP_CAPSTAN_ITEM.get(),1));
        kept.add(stack(TOP,CULTURE_FLOAT_ITEM.get(),1));
        kept.add(stack(BOTTOM,KELP_DROPPER_ITEM.get(),1));
        kept.add(stack(BOTTOM,Items.KELP,1));
        if(inland)kept.add(stack(LEFT,MARICULTURE_INLET_ITEM.get(),1));
        int work=strokes(inland);
        return MachineRecipes.card(MachineRecipe.Machine.FORESTRY,inland?"kelp_channel":"kelp_ocean",
                K+(inland?"channel":"ocean"),List.of(),List.copyOf(kept),
                List.of(stack(FRONT,Items.KELP,KelpFarm.YIELD)),
                new ProcessStats(ProcessStats.Power.WHEEL,work,KelpFarm.CYCLE,0),
                inland?List.of(waterInput(WATER)):List.of(),
                bill(inland),text(K+"root"));
    }
    private static int strokes(boolean inland){
        return KelpFarm.HARVEST_STROKES+(inland?STAGES*KelpFarm.GROWTH_STROKES:0);
    }
    private static boolean inland(MachineRecipe r){return r.id().getPath().endsWith("_channel");}
    private static Component bill(boolean inland){
        return inland?text(K+"inland_bill",KelpFarm.WATER,WATER,strokes(true),KelpFarm.YIELD)
                     :text(K+"coast_bill",strokes(false),KelpFarm.YIELD);
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        String[] hints={"winch","float","rope","root","inlet"};
        for(int i=0;i<r.kept().size();i++)
            ProcessIndicators.retained(b,r.kept().get(i),9+31*i,100,
                    i==2?text(K+hints[i],KelpFarm.DEPTH):text(K+hints[i]));
        ProcessIndicators.stack(b,RecipeIngredientRole.OUTPUT,r.outputs().getFirst(),175,62,bill(inland(r)));
        if(inland(r))ProcessLayout.liquid(b,r.liquids().getFirst(),bucket,"kelp_inlet",8,43,13,43)
                .addRichTooltipCallback(ProcessLayout.hint(bill(true),text(K+"inlet")));
    }
    KelpLinePlate(MachineRecipe r){super(r,null,new Track(41,94,129));inland=inland(r);}
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(2,20,202,91,0xff14272f);
        g.fill(32,49,158,86,0xff254a54);g.fill(32,50,158,51,0xff62918a);
        g.fill(35,85,160,88,0xff37403e);
        g.fill(43,44,151,48,0xff9a7b59);g.fill(42,47,153,50,0xff515b4e);
        g.fill(145,37,156,48,0xff455c62);g.fill(146,39,154,42,0xffaa805d);
        for(int x=61;x<=131;x+=35)g.fill(x,49,x+1,82,0xff938666);
        if(inland(r)){g.fill(24,43,51,46,0xff566766);g.fill(24,46,37,53,0xff827052);}
    }
    @Override int keyAt(double x,double y){return x>=120&&x<=163&&y>=24&&y<=38?0:-1;}
    private boolean covered(){return preview().setting(0,0)==1;}
    @Override void pressKey(int k){if(k==0)preview().settingAt(0,covered()?0:1);}
    private static void frond(GuiGraphicsExtractor g,int x,int bottom,int h,int skew){
        int stem=0xff78936a,leaf=0xff6d9878,lit=0xff9daf78;
        g.fill(x,bottom-h,x+2,bottom,stem);
        for(int k=4;k<h;k+=5){
            int y=bottom-k;
            if((k+skew)%2==0){g.fill(x+1,y-1,x+6,y+1,leaf);g.fill(x+4,y-2,x+7,y-1,lit);}
            else {g.fill(x-4,y-1,x+1,y+1,leaf);g.fill(x-5,y-2,x-2,y-1,lit);}
        }
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        boolean shade=covered();float phase=f.phase();
        g.fill(120,24,164,37,shade?0xff484e47:0xff33545a);
        ProcessArt.text(g,text(K+(shade?"covered":"daylight")),142,26,39,shade?SILVER:PAPER);
        ProcessArt.text(g,text(K+(inland?"channel_short":"ocean_short"),WATER,strokes(inland)),65,26,91,SILVER);
        if(shade)g.fill(86,41,105,44,0xff6c6e5c);
        if(inland){int w=phase<.7f?Math.min(24,(int)(phase*175)%26):0;if(w>0)g.fill(27,44,27+w,45,WATER_COLOR);}
        for(int i=0;i<3;i++){
            float t=(shade&&i==1)?0:Math.clamp((phase-i*.06f)*1.72f,0,1);
            if(phase>.82f)t=0;
            frond(g,61+35*i,79-i%2*8,4+Math.round((19-i%2*4)*t),i);
        }
        if(phase>=.8f&&phase<.93f)g.fill(153,44,157,47,0xff88a982);
        ProcessIndicators.rail(g,41,94,129,phase,MINT);
    }
    private static final int WATER_COLOR=0xff71aba8;
    @Override Component stage(double p){return text(K+(p<.78?"growing":"winding"));}
    @Override Component inspectionLabel(double p){return stage(p);}
    @Override void describePosition(ITooltipBuilder t,double p){t.add(stage(p));t.add(bill(inland));}
    @Override void describeProcess(ITooltipBuilder t,double x,double y){
        if(keyAt(x,y)==0){t.add(text(K+"try"));return;}
        if(y>50&&x>=35&&x<=154)t.add(text(K+"rope",KelpFarm.DEPTH));
        t.add(bill(inland));
    }
}
