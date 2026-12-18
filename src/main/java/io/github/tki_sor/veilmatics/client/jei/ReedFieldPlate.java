package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.ReedTerrace;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// Side cut through two real field levels. Choosing an inlet moves the head
/// of water, not the fields: the lower inlet cannot pay to irrigate uphill.
final class ReedFieldPlate extends ProcessPlate {
    private static final String K="field.";
    private static final int BILL=3*ReedTerrace.WATER;
    static MachineRecipe card(){
        return MachineRecipes.card(MachineRecipe.Machine.FORESTRY,"terrace","field.harvest",List.of(),
                List.of(stack(REAR,TERRACE_HEADGATE_ITEM.get(),1),stack(TOP,TERRACE_INLET_ITEM.get(),1),
                        stack(BOTTOM,REED_TERRACE_ITEM.get(),1),stack(RIGHT,CANE_REEL_ITEM.get(),1),
                        stack(LEFT,CANE_PLANTER_ITEM.get(),1),stack(BOTTOM,Items.SUGAR_CANE,1)),
                List.of(stack(FRONT,Items.SUGAR_CANE,ReedTerrace.YIELD)),ProcessStats.unpowered(ReedTerrace.BEAT*3),
                List.of(waterInput(BILL)),text(K+"root"),text(K+"bill",BILL,ReedTerrace.YIELD));
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        String[] tip={"gate","high","soil","cutter","plant","root"};
        for(int i=0;i<tip.length;i++)ProcessIndicators.retained(b,r.kept().get(i),8+28*i,100,text(K+tip[i]));
        ProcessIndicators.stack(b,RecipeIngredientRole.OUTPUT,r.outputs().getFirst(),177,67,text(K+"bill",BILL,ReedTerrace.YIELD));
        ProcessLayout.liquid(b,r.liquids().getFirst(),bucket,"terrace_water",11,29,12,51)
                .addRichTooltipCallback(ProcessLayout.hint(text(K+"bill",BILL,ReedTerrace.YIELD)));
    }
    ReedFieldPlate(MachineRecipe r){super(r,null,new Track(42,94,127));}
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(2,20,202,92,0xff12252b);
        // Section of the upper bench and its spill lip, then the lower ground.
        g.fill(63,50,110,56,0xff5d5b49);g.fill(63,56,106,78,0xff383f39);
        g.fill(106,57,110,77,0xff746852);g.fill(108,77,168,83,0xff5b5845);
        g.fill(105,83,172,89,0xff383f39);
        for(int x=63;x<106;x+=12){g.fill(x+1,53,x+4,54,0xff434b40);g.fill(x+6,55,x+8,56,0xff6d6450);}
        for(int x=110;x<163;x+=12)g.fill(x+3,81,x+6,82,0xff424a40);
    }
    private boolean high(){return preview().setting(0,0)==1;}
    @Override int keyAt(double x,double y){
        if(x<25||x>61)return -1;
        if(y>=41&&y<=56)return 1;
        if(y>=67&&y<=83)return 0;
        return -1;
    }
    @Override void pressKey(int index){if(index==0||index==1)preview().settingAt(0,index);}
    private static void gate(GuiGraphicsExtractor g,int y,boolean chosen,String key){
        g.fill(26,y-3,60,y+9,chosen?0xff335253:0xff23363a);
        g.fill(26,y-3,28,y+9,chosen?MINT:0xff61757a);
        ProcessArt.text(g,text(K+key),44,y-2,28,chosen?PAPER:SILVER);
    }
    private static void stalk(GuiGraphicsExtractor g,int x,int y,int h,boolean wet){
        int fresh=wet?0xff93a579:0xff697955;
        g.fill(x,y-h,x+3,y,fresh);g.fill(x+2,y-h,x+3,y,0xff506f5a);
        for(int dy=4;dy<h;dy+=6)g.fill(x,y-dy-1,x+3,y-dy,0xffbdd09a);
        if(h>7){g.fill(x-3,y-h+3,x,y-h+5,0xff61866c);g.fill(x-4,y-h+1,x-2,y-h+3,0xff87a27d);}
        if(h>13){g.fill(x+2,y-h+5,x+6,y-h+6,0xff70936f);g.fill(x+5,y-h+3,x+7,y-h+5,0xff91ae81);}
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        boolean upper=high();float phase=f.phase();
        gate(g,46,upper,"upper");gate(g,72,!upper,"lower");
        int wet=0xff52929a,shine=0xff8db6af;
        if(upper){
            int edge=61+(int)(49*Math.min(1,phase*6));
            g.fill(61,49,edge,51,wet);
            if(phase>.17f){int y=51+(int)(25*Math.min(1,(phase-.17f)*8));g.fill(109,50,111,y,shine);}
        }else{
            g.fill(61,76,109,78,wet);
        }
        float downstream=Math.clamp((phase-(upper?.29f:.08f))*4,0,1);
        if(downstream>0)g.fill(110,76,110+(int)(56*downstream),78,wet);
        for(int i=0;i<3;i++){
            float upperStage=Math.clamp((phase-.08f)*1.22f,0,1),lowerStage=Math.clamp((phase-(upper?.31f:.12f))*1.45f,0,1);
            stalk(g,69+12*i,48,4+(upper?(int)(14*upperStage):0),upper);
            stalk(g,118+16*i,75,4+(int)(15*lowerStage),true);
        }
        ProcessArt.text(g,text(K+"bill_short",BILL,ReedTerrace.YIELD),115,23,100,SILVER);
        ProcessIndicators.rail(g,42,94,127,phase,MINT);
    }
    @Override Component inspectionLabel(double phase){return text(K+(high()?"drop":"level"));}
    @Override Component stage(double phase){return inspectionLabel(phase);}
    @Override void describePosition(ITooltipBuilder t,double phase){t.add(text(K+"bill",BILL,ReedTerrace.YIELD));}
    @Override void describeProcess(ITooltipBuilder t,double x,double y){
        if(keyAt(x,y)>=0){t.add(text(K+"try"));t.add(text(K+(keyAt(x,y)==1?"drop":"level")));return;}
        if(y<59){t.add(text(K+(high()?"drop":"level")));return;}
        t.add(text(K+"root"));t.add(text(K+"cutter"));
    }
}
