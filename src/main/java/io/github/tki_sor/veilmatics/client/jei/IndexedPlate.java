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

/// Instead of a symbolic arrow, show the section gripped by the two or four jaws.
// Stable silhouette of the physical support shoes shows what is rotating above them.
final class IndexedPlate extends ProcessPlate{
    private final boolean four,rim;
    static List<MachineRecipe> gearwork(List<MachineRecipe> other){
        var result=new ArrayList<>(other);result.add(card(false,false));
        if(FormedBoring.steppedBlank()!=Items.AIR)result.add(card(false,true));
        if(FormedBoring.emitterProduct()!=Items.AIR)result.add(card(true,false));
        if(FormedBoring.ringStock()!=Items.AIR)result.add(rim());return List.copyOf(result);
    }
    private static MachineRecipe card(boolean f,boolean forged){
        var in=f?List.of(stack(Port.REAR,MOON_STEEL.get(),2),stack(Port.LEFT,PLANT_FRAME_ITEM.get(),1),stack(Port.RIGHT,MOTOR_COIL.get(),1),stack(Port.TOP,MOON_LENS_ITEM.get(),1)):
            List.of(stack(Port.REAR,STEEL_PLATE.get(),forged?1:2),stack(Port.LEFT,forged?FormedBoring.steppedBlank():SHAFT_ITEM.get(),forged?1:2),stack(Port.TOP,PRECISION_BEARING.get(),1));
        int w=forged?FormedBoring.forgedCrankWorkJ():FormedBoring.indexWorkJ(f),servo=FormedBoring.indexTravelJ(1,f?1:0);
        return MachineRecipes.card(Machine.GEARWORK,f?"index_emitter":forged?"index_forged_crank":"index_crank",f?"index.four":forged?"index.forged":"index.two",in,
            List.of(stack(Port.REAR,PRECISION_WORKS_ITEM.get(),1),stack(Port.TOP,PROFILE_SPINDLE_ITEM.get(),1),stack(Port.LEFT,ROTARY_FIXTURE_ITEM.get(),1),stack(Port.RIGHT,INDEX_BEARING_ITEM.get(),f?4:2)),
            List.of(stack(Port.FRONT,f?FormedBoring.emitterProduct():ENGINE_CRANK_THROW_ITEM.get(),1)),
            new ProcessStats(ProcessStats.Power.GRID_IN,w+servo,FormedBoring.indexExampleTicks(f)-(forged?FormedBoring.CYCLE*(FormedBoring.indexWorkJ(false)-w)/FormedBoring.WORK_J:0),0),text(f?"index.cross":"index.opposing"));
    }
    static MachineRecipe rim(){
        int joules=FormedBoring.rimWorkJ(),servo=FormedBoring.indexTravelJ(2,2);
        return MachineRecipes.card(Machine.GEARWORK,"index_gear_ring","index.rim",
            List.of(stack(Port.LEFT,FormedBoring.ringStock(),1),stack(Port.TOP,PRECISION_BEARING.get(),1)),
            List.of(stack(Port.REAR,PRECISION_WORKS_ITEM.get(),1),stack(Port.TOP,PROFILE_SPINDLE_ITEM.get(),1),stack(Port.LEFT,ROTARY_FIXTURE_ITEM.get(),1),stack(Port.RIGHT,INDEX_BEARING_ITEM.get(),8)),
            List.of(stack(Port.FRONT,BULL_WHEEL_ITEM.get(),1)),
            new ProcessStats(ProcessStats.Power.GRID_IN,joules+servo,FormedBoring.CYCLE*joules/FormedBoring.WORK_J+8*io.github.tki_sor.veilmatics.simulation.PowerWindow.TICKS,0),text("index.cut_rim"));
    }
    IndexedPlate(MachineRecipe r){super(r,null,new Track(46,109,110),r.stats().ticks());rim=r.outputs().getFirst().alternatives().getFirst()==BULL_WHEEL_ITEM.get();four=r.inputs().size()==4||rim;}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long unused){
        for(int i=0;i<r.inputs().size();i++)ProcessIndicators.stack(b,INPUT,r.inputs().get(i),6+i%2*20,39+i/2*22);
        ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),181,49);
        for(int i=0;i<r.kept().size();i++)ProcessIndicators.stack(b,CRAFTING_STATION,r.kept().get(i),62+i*21,85);
    }
    static void background(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,19,204,122,0xff12232b);g.fill(50,33,164,79,0xff1b3038);
        for(int i=0;i<r.inputs().size();i++)CrusherGauge.socket(g,6+i%2*20,39+i/2*22,SILVER);
        CrusherGauge.socket(g,181,49,MINT);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame frame){
        int jaws=four?4:2,faces=rim?8:jaws;double full=Math.min(.99999,frame.phase())*faces;
        double u=full%1,turn=Math.clamp((u-.60)/.40,0,1);int n=(int)full;
        // A platen dwells for cutting, then clocks its way round to the next face.
        double phi=2*Math.PI*(n+turn)/faces;
        for(int i=0;i<8;i++){double a=i*Math.PI/4;
            int x=105+(int)Math.round(29*Math.cos(a)),y=55+(int)Math.round(19*Math.sin(a));
            g.fill(x-1,y-1,x+2,y+2,(i%2==0?0xff73878b:0xff435b64));}
        for(int i=0;i<jaws;i++){double theta=Math.PI*2*i/jaws;
            int fx=105+(int)(23*Math.cos(theta)),fy=55+(int)(13*Math.sin(theta));
            g.fill(fx-3,fy-1,fx+4,fy+3,0xff465d65);
            int oldX=105,oldY=55;
            for(int k=1;k<=14;k++){int x=105+(int)Math.round(23*k/14d*Math.cos(theta+phi)),y=55+(int)Math.round(13*k/14d*Math.sin(theta+phi));
                g.fill(Math.min(oldX,x),Math.min(oldY,y),Math.max(oldX,x)+2,Math.max(oldY,y)+2,0xff769194);oldX=x;oldY=y;}
            g.fill(oldX-2,oldY-2,oldX+3,oldY+2,0xffbf936a);
        }
        if(rim)for(int k=0;k<24;k++){
            double a=k*Math.PI/12+phi;int x=105+(int)Math.round(21*Math.cos(a)),y=55+(int)Math.round(11*Math.sin(a));
            g.fill(x-1,y-1,x+2,y+2,k<3*n+(u>.6?3:0)?0xffbbc8c4:0xff6b858b);
        }
        g.fill(101,51,111,60,0xff66787e);g.fill(104,53,108,57,0xff20343d);
        g.fill(136,52,148,56,u<.60?0xffd9b384:0xff63777d);
        ProcessIndicators.electric(g,8,22,54,rates().power(),false);ProcessArt.text(g,rates().duration(),164,25,55,SILVER);
        ProcessIndicators.rail(g,46,109,110,frame.phase(),MINT);
    }
    @Override Component stage(double t){return text(rim?"index.cut_rim":four?"index.cross":"index.opposing");}
    @Override void describeProcess(ITooltipBuilder b,double x,double y){
        if(ProcessIndicators.inside(x,y,48,30,114,51))b.add(stage(0));
        if(ProcessIndicators.inside(x,y,4,19,198,14)||ProcessIndicators.inside(x,y,40,105,122,11))b.add(text("index.power",rates().energy()));
    }
}
