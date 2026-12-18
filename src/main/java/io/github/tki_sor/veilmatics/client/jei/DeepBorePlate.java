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
import net.minecraft.world.item.Items;

/// The cutaway is a gauge, not a second set of recipe rules. Same stroke test as the plant.
final class DeepBorePlate extends ProcessPlate {
    static MachineRecipe card(){return MachineRecipes.card(MachineRecipe.Machine.GEARWORK,"bore_steam_cylinder","deep_bore.name",
        List.of(stack(MachineRecipe.Port.LEFT,ROLLED_STEEL_SLEEVE.get(),1),stack(MachineRecipe.Port.TOP,Items.PISTON,1),
                stack(MachineRecipe.Port.REAR,COPPER_STRIP.get(),2),stack(MachineRecipe.Port.RIGHT,STEAM_DUCT_ITEM.get(),1)),
        List.of(stack(MachineRecipe.Port.TOP,TURNING_HEADSTOCK_ITEM.get(),1),stack(MachineRecipe.Port.REAR,TURNING_TAILSTOCK_ITEM.get(),1),stack(MachineRecipe.Port.RIGHT,BORING_BAR_GUIDE_ITEM.get(),1)),
        List.of(stack(MachineRecipe.Port.FRONT,POWER_CYLINDER_ITEM.get(),1)),new ProcessStats(ProcessStats.Power.GRID_IN,CenterLathe.cut(CenterLathe.CYLINDER),160,0),text("deep_bore.adjust"));}
    DeepBorePlate(MachineRecipe r){super(r,null,new Track(40,105,120),r.stats().ticks());}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        for(int i=0;i<4;i++)ProcessIndicators.stack(b,INPUT,r.inputs().get(i),7+(i%2)*20,44+(i/2)*21);
        ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),180,49);
    }
    static void background(GuiGraphicsExtractor g,MachineRecipe r){g.fill(0,19,204,120,0xff152932);g.fill(46,65,172,69,0xff344d56);g.fill(46,69,172,71,0xff213c44);}
    private int span(){return preview().setting(0,4);}
    private int guides(){return preview().setting(1,2);}
    private boolean valid(){return CenterLathe.through(span(),span()>4?3:span(),guides());}
    private void changed(){preview().load(valid()?100:0,now());}
    @Override boolean regulator(double x,double y){return ProcessIndicators.inside(x,y,79,38,84,29);}
    @Override void beginAdjust(double x,double y){adjust(x,y);}
    @Override void adjust(double x,double y){preview().settingAt(0,Math.clamp((int)Math.round((x-52)/14),3,7));changed();}
    @Override int keyAt(double x,double y){return ProcessIndicators.inside(x,y,103,75,60,12)?Math.clamp((int)((x-103)/15),0,3):-1;}
    @Override void pressKey(int k){preview().settingAt(1,k+1);changed();}
    @Override Component stage(double q){return text(!valid()?"deep_bore.short":q<.78?"deep_bore.bore":"deep_bore.return");}
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        int n=span(),end=52+n*14;boolean good=valid();float t=good?f.phase():0;float travel=t<.78f?t/.78f:(1-t)/.22f;
        g.fill(45,41,54,65,0xff698088);g.fill(52,44,end-5,48,0xff9aaab0);g.fill(52,58,end-5,62,0xff8b9da1);
        g.fill(end-4,46,end+5,65,0xff627983);
        if(n>4){int mid=52+14*(n/2);g.fill(mid-3,59,mid+3,66,0xffb78e67);}
        int back=end-5,tip=good?back-Math.round((end-58)*Math.clamp(travel,0,1)):back-1;
        g.fill(tip,52,back+6,54,0xffab9b81);g.fill(tip,49,tip+2,54,0xffdeaa6b);
        for(int i=0;i<4;i++){int x=103+15*i;g.fill(x,77,x+11,84,i<guides()?0xffab795a:0xff3d555d);g.fill(x+2,79,x+9,81,i<guides()?0xff7fbbc1:0xff2d414a);}
        ProcessIndicators.electric(g,8,22,54,rates().power(),false);ProcessArt.text(g,rates().duration(),170,28,52,SILVER);ProcessIndicators.rail(g,40,105,120,t,good?MINT:GOLD);
    }
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){if(ProcessIndicators.inside(x,y,47,38,125,49)){tip.add(text("deep_bore.adjust"));tip.add(text("deep_bore.reach",span(),guides()*2));}}
}
