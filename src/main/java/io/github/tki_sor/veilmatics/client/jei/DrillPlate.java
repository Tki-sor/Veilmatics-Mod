package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.FormedBoring;
import java.util.*;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// Plan view of the actual tool path. The return to the work bed is part of
/// the drawing; the work rating does not pretend all player-built spans are equal.
final class DrillPlate extends ProcessPlate{
    private final boolean screen;
    static MachineRecipe recipe(boolean screen){
        var inputs=new ArrayList<MachineRecipe.Stack>();inputs.add(stack(Port.REAR,screen?IRON_PLATE.get():STEEL_PLATE.get(),1));
        inputs.add(stack(Port.LEFT,FLUID_PIPE_ITEM.get(),2));inputs.add(stack(Port.RIGHT,COPPER_STRIP.get(),screen?1:3));if(screen)inputs.add(stack(Port.TOP,Items.IRON_BARS,3));
        int energy=FormedBoring.templateWorkJ(screen);
        return MachineRecipes.card(Machine.GEARWORK,screen?"drill_intake_plate":"bore_exchange_plate",screen?"drill.screen":"drill.tubes",inputs,
            List.of(stack(Port.LEFT,PRECISION_WORKS_ITEM.get(),1),stack(Port.TOP,PORTAL_HEADSTOCK_ITEM.get(),1),stack(Port.REAR,WORKHOLDING_BED_ITEM.get(),1),stack(Port.FRONT,DRILL_JIG_ITEM.get(),screen?3:2)),
            List.of(stack(Port.FRONT,screen?SHORE_INTAKE_ITEM.get():BORE_EXCHANGER_ITEM.get(),1)),
            new ProcessStats(ProcessStats.Power.GRID_IN,energy,FormedBoring.CYCLE*energy/FormedBoring.WORK_J,0),text(screen?"drill.area":"drill.line"));
    }
    DrillPlate(MachineRecipe r){super(r,null,new Track(46,109,110),r.stats().ticks());screen=r.inputs().size()==4;}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long snap){
        for(int i=0;i<r.inputs().size();i++)ProcessIndicators.stack(b,INPUT,r.inputs().get(i),6+i%2*20,39+i/2*22);
        ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),181,49);
        for(int i=0;i<r.kept().size();i++)ProcessIndicators.stack(b,CRAFTING_STATION,r.kept().get(i),62+i*21,85);
    }
    static void background(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,19,204,122,0xff12232b);g.fill(45,34,163,78,0xff233941);
        for(int x=48;x<=158;x+=10)for(int y=36;y<=73;y+=10)g.fill(x,y,x+1,y+1,0xff40535a);
        g.fill(48,36,52,75,0xff566a71);g.fill(155,36,159,75,0xff566a71);
        for(int i=0;i<r.inputs().size();i++)CrusherGauge.socket(g,6+i%2*20,39+i/2*22,SILVER);
        CrusherGauge.socket(g,181,49,MINT);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        // Distinct consecutive dwells show exactly what the extra transverse jig enables.
        int[] xs=screen?new int[]{60,86,124,124,60}:new int[]{60,86,124,60};
        int[] ys=screen?new int[]{58,47,47,65,58}:new int[]{58,47,47,58};
        float h=Math.min(.99999f,f.phase())*(xs.length-1);int leg=(int)h;float u=Math.min(1,(h-leg)/.6f);
        int x=Math.round(xs[leg]+(xs[leg+1]-xs[leg])*u),y=Math.round(ys[leg]+(ys[leg+1]-ys[leg])*u);
        g.fill(55,54,66,64,0xff536d70);
        for(int i=1;i<xs.length-1;i++){int a=xs[i],b=ys[i];
            g.fill(a-7,b-6,a+8,b+7,0xff50666b);g.fill(a-4,b-4,a+5,b+5,0xffbc8559);
            g.fill(a-2,b-2,a+3,b+3,leg>=i?0xff70c8ba:0xff16272c);}
        g.fill(48,y-2,159,y+1,0xff698489);g.fill(x-4,y-6,x+5,y-2,0xffddab79);g.fill(x-2,y-2,x+3,y+2,0xffedd0a4);
        ProcessIndicators.electric(g,8,22,54,rates().power(),false);ProcessArt.text(g,rates().duration(),164,25,55,SILVER);
        ProcessIndicators.rail(g,46,109,110,f.phase(),MINT);
    }
    @Override Component stage(double t){return text(screen?"drill.area":"drill.line");}
    @Override void describeProcess(ITooltipBuilder b,double x,double y){
        if(ProcessIndicators.inside(x,y,44,33,121,46))b.add(stage(0));
        if(ProcessIndicators.inside(x,y,4,19,197,15)||ProcessIndicators.inside(x,y,41,104,120,11))b.add(text("drill.travel",rates().energy()));
    }
}
