package io.github.tki_sor.veilmatics.client.jei;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.CenterLathe;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Move the two centers and toggle supports at real build cells. Unsupported
/// configurations remain on the drawing with stopped animation.
final class CenterPlate extends ProcessPlate {
    private final int job;private static final int EDGE=48,PITCH=12;
    static MachineRecipe card(boolean longer){
        int j=longer?CenterLathe.HEAVY:CenterLathe.LIGHT;
        return MachineRecipes.card(MachineRecipe.Machine.GEARWORK,longer?"turn_wheel_axle":"turn_flywheel_axle",longer?"lathe.long":"lathe.short",
           List.of(stack(MachineRecipe.Port.LEFT,SHAFT_ITEM.get(),longer?3:2),stack(MachineRecipe.Port.TOP,longer?STEEL_PLATE.get():PRECISION_BEARING.get(),longer?2:1)),
           longer?List.of(stack(MachineRecipe.Port.REAR,TURNING_HEADSTOCK_ITEM.get(),1),stack(MachineRecipe.Port.RIGHT,TURNING_TAILSTOCK_ITEM.get(),1),stack(MachineRecipe.Port.TOP,BEAM_STEADY_ITEM.get(),1)):
                  List.of(stack(MachineRecipe.Port.REAR,TURNING_HEADSTOCK_ITEM.get(),1),stack(MachineRecipe.Port.RIGHT,TURNING_TAILSTOCK_ITEM.get(),1)),
           List.of(stack(MachineRecipe.Port.FRONT,CenterLathe.product(j),1)),new ProcessStats(ProcessStats.Power.GRID_IN,CenterLathe.cut(j),CenterLathe.cut(j)/100,0),text("lathe.adjust"));
    }
    CenterPlate(MachineRecipe r){super(r,null,new Track(41,105,121),r.stats().ticks());job=r.outputs().getFirst().alternatives().getFirst()==WHEEL_AXLE_ITEM.get()?CenterLathe.HEAVY:CenterLathe.LIGHT;}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        ProcessIndicators.stack(b,INPUT,r.inputs().get(0),6,39);ProcessIndicators.stack(b,INPUT,r.inputs().get(1),6,63);ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),179,50);
        for(int i=0;i<r.kept().size();i++)ProcessIndicators.stack(b,CRAFTING_STATION,r.kept().get(i),63+21*i,82,text("lathe.clear"));
    }
    static void background(GuiGraphicsExtractor g,MachineRecipe r){g.fill(0,19,204,120,0xff152932);g.fill(37,66,166,70,0xff38515a);g.fill(37,70,166,72,0xff223d46);}
    private int length(){return preview().setting(0,job==CenterLathe.HEAVY?6:2);}
    private int rests(){return preview().setting(1,job==CenterLathe.HEAVY?8:0);}
    private int rear(){return preview().setting(2,0);}
    private int rods(){return job==CenterLathe.HEAVY?3:2;}
    private boolean feedReady(){return rear()==0||rear()>=rods();}
    private boolean valid(){return feedReady()&&CenterLathe.supports(job,length(),CenterLathe.freeInterval(length(),rests()));}
    private void timing(){preview().load(valid()?100:0,now());}
    @Override boolean regulator(double x,double y){return ProcessIndicators.inside(x,y,EDGE+PITCH*2-5,42,CenterLathe.MAX*PITCH-12,20);}
    @Override void beginAdjust(double x,double y){adjust(x,y);}
    @Override void adjust(double x,double y){preview().settingAt(0,Math.clamp((int)Math.round((x-EDGE)/PITCH),2,CenterLathe.MAX));timing();}
    @Override int keyAt(double x,double y){if(ProcessIndicators.inside(x,y,24,44,17,20))return 20;if(y<65||y>78)return -1;int i=(int)Math.round((x-EDGE)/PITCH);return i>=1&&i<length()?i:-1;}
    @Override void pressKey(int k){if(k==20)preview().settingAt(2,(rear()+1)%4);else preview().settingAt(1,rests()^(1<<k));timing();}
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        int n=length(),m=rests(),end=EDGE+PITCH*n;boolean ready=valid();float t=ready?f.phase():0;
        for(int lane=0;lane<3;lane++){
            int x=38-5*lane;boolean on=lane<rear();int rim=on?(feedReady()?0xff9e885e:0xffb78450):0xff34484c;
            g.fill(x-3,51,x-2,58,rim);g.fill(x,51,x+1,58,rim);g.fill(x-2,56,x,59,rim);
            if(on){g.fill(x-3,52,x+1,54,0xffb7b8a9);g.fill(x-3,58,x+1,60,0xff273e46);}
        }
        g.fill(EDGE-7,45,EDGE+3,66,0xff556d75);g.fill(EDGE,48,EDGE+6,56,0xffbb8051);g.fill(end-4,52,end+6,66,0xff70868a);g.fill(end-6,50,end+4,55,0xffc39267);
        for(int i=1;i<n;i++){int x=EDGE+PITCH*i;g.fill(x-2,70,x+3,73,(m&(1<<i))!=0?MINT:0xff6c8388);
            if((m&(1<<i))!=0){g.fill(x-3,55,x+3,67,0xff5e7377);g.fill(x-4,52,x-2,59,0xffbe8b5f);g.fill(x+2,52,x+4,59,0xffbe8b5f);}}
        g.fill(EDGE+5,51,end-5,55,ready?0xffa0b3b5:0xff4c626a);g.fill(EDGE+5,51,end-5,52,ready?0xffc2cbca:0xff61777d);
        if(ready){float move=t<.64f?t/.64f:(1-t)/.36f;int x=EDGE+7+Math.round(Math.max(1,end-EDGE-14)*move);g.fill(x-4,58,x+5,65,0xff94806b);g.fill(x-2,55,x+2,60,0xffd39c6e);g.fill(x-5,63,x+6,65,0xff617983);}
        ProcessIndicators.electric(g,8,22,54,rates().power(),false);ProcessArt.text(g,rates().duration(),169,28,52,SILVER);ProcessIndicators.rail(g,41,105,121,t,ready?MINT:GOLD);
    }
    @Override Component stage(double t){return !feedReady()?text("lathe.rear_short",rods()):!valid()?text("lathe.unfit"):text(t<.64?"lathe.rough":"lathe.finish");}
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        if(ProcessIndicators.inside(x,y,24,44,17,20)){tip.add(BAR_FEED_CRADLE_ITEM.get().getDefaultInstance().getHoverName());tip.add(rear()==0?text("lathe.rear_off"):text("lathe.rear_on",rear(),rods()));}
        else if(ProcessIndicators.inside(x,y,41,40,131,40)){tip.add(text("lathe.adjust"));tip.add(text("lathe.free",CenterLathe.freeInterval(length(),rests())));}
        else if(ProcessIndicators.inside(x,y,38,98,127,16))tip.add(text("boring.energy",rates().energy()));
    }
}
