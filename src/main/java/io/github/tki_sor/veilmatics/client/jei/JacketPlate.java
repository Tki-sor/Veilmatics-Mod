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
import java.util.List;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Cross-section of the through bore and compression collars. Neither the
/// location of the vise nor the exterior jacket connection is a fixed blueprint.
final class JacketPlate extends ProcessPlate {
    static MachineRecipe recipe(){
        return MachineRecipes.card(Machine.GEARWORK,"foundry_jacket","jacket.title",
            List.of(stack(Port.REAR,IRON_BLANK.get(),1),stack(Port.FRONT,FLUID_PIPE_ITEM.get(),2),stack(Port.TOP,COPPER_STRIP.get(),2)),
            List.of(stack(Port.LEFT,PRECISION_WORKS_ITEM.get(),1),stack(Port.FRONT,PIPE_VISE_ITEM.get(),1),stack(Port.RIGHT,BORING_SLIDE_ITEM.get(),1)),
            List.of(stack(Port.FRONT,FOUNDRY_TUYERE_ITEM.get(),1)),
            new ProcessStats(ProcessStats.Power.GRID_IN,JACKET_J,JACKET_TICKS,0),text("jacket.use"));
    }
    JacketPlate(MachineRecipe r){super(r,null,new Track(40,102,120),JACKET_TICKS);}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        for(int i=0;i<3;i++)ProcessIndicators.stack(b,INPUT,r.inputs().get(i),7,34+21*i);
        for(int i=0;i<3;i++)ProcessIndicators.stack(b,CRAFTING_STATION,r.kept().get(i),67+21*i,79,text("jacket.use"));
        ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),177,49);
    }
    static void background(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,19,204,120,0xff142830);g.fill(47,66,154,70,0xff314b54);
        for(int i=0;i<3;i++){CrusherGauge.socket(g,7,34+21*i,SILVER);CrusherGauge.socket(g,67+21*i,79,GOLD);}
        CrusherGauge.socket(g,177,49,MINT);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        float t=f.phase(), bore=JACKET_BORE_J/(float)JACKET_J;
        int stop=68+Math.round(64*Math.min(1,t/bore));
        g.fill(69,43,132,64,0xff7b939b);g.fill(69,46,132,62,0xff536d77);g.fill(69,50,stop,58,0xff192d37);
        if(t<bore){
            g.fill(48,51,stop+2,57,0xff9eb6b9);g.fill(stop,50,stop+5,58,0xffb88b64);
        }else{
            float fit=Math.clamp((t-bore)/(1-bore),0,1);int left=61+Math.round(fit*10),right=136-Math.round(fit*9);
            for(int x:new int[]{left,right}) {
                g.fill(x-5,48,x+6,51,0xff8eb5b6);g.fill(x-5,57,x+6,60,0xff608587);
                g.fill(x,44,x+3,50,0xffbe9067);g.fill(x,58,x+3,64,0xffa47858);
            }
        }
        ProcessIndicators.electric(g,8,22,55,rates().power(),false);
        io.github.tki_sor.veilmatics.client.process.ProcessArt.text(g,rates().duration(),168,28,53,SILVER);
        ProcessIndicators.rail(g,40,102,120,t,MINT);
    }
    @Override Component stage(double t){return text(t<JACKET_BORE_J/(double)JACKET_J?"jacket.bore":"jacket.seal");}
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        if(ProcessIndicators.inside(x,y,42,33,115,42))tip.add(text("jacket.use"));
        if(ProcessIndicators.inside(x,y,40,96,120,14))tip.add(text("jacket.energy",rates().energy()));
    }
}
