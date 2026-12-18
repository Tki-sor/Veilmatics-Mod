package io.github.tki_sor.veilmatics.client.jei;

import java.util.List;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.*;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// A plan view of the four real stops. Changing hand reverses the insertion
/// station and the fork as well as the direction in which parts travel.
final class IndexingProcessPlate extends ProcessPlate {
    static MachineRecipe card(boolean cells) {
        return MachineRecipes.card(MachineRecipe.Machine.ASSEMBLY,cells?"index_cells":"index_cable","carousel."+(cells?"cells":"cable"),
            List.of(stack(REAR,cells?STEEL_PLATE.get():Items.COPPER_INGOT,2),stack(RIGHT,cells?ETCHED_CRYSTAL.get():IRON_PLATE.get(),1)),
            List.of(stack(BOTTOM,ASSEMBLY_INDEXER_ITEM.get(),1),stack(LEFT,ASSEMBLY_NEST_ITEM.get(),4),stack(TOP,ASSEMBLY_RAM_ITEM.get(),1),
                stack(LEFT,STOCK_GRIP_ITEM.get(),2),stack(FRONT,TRANSFER_TRAY_ITEM.get(),1)),
            List.of(stack(FRONT,cells?MOON_CELL.get():POWER_CABLE_ITEM.get(),cells?2:8)),new ProcessStats(ProcessStats.Power.GRID_IN,Electrical.ASSEMBLY_J,Electrical.WORKSHOP_TICKS,0),
            text("carousel.frame"),text("carousel.use"));
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket) {
        ProcessIndicators.stack(b,INPUT,r.inputs().get(0),9,29);
        ProcessIndicators.stack(b,INPUT,r.inputs().get(1),9,59);
        ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),177,42);
        for(int i=0;i<r.kept().size();i++)ProcessIndicators.retained(b,r.kept().get(i),8+i*25,101,text("carousel.frame"));
    }
    IndexingProcessPlate(MachineRecipe r){super(r,null,new Track(43,90,119),Electrical.WORKSHOP_TICKS);}
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){g.fill(32,17,173,88,0xff13252e);}
    private boolean mirror(){return preview().setting(0,0)!=0;}
    @Override int keyAt(double x,double y){return x>=140&&x<=170&&y>70&&y<=88?0:-1;}
    @Override void pressKey(int key){if(key==0)preview().settingAt(0,mirror()?0:1);}
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame frame){
        int cx=99,cy=52;
        for(int y=-24;y<=24;y++){int w=(int)Math.sqrt(24*24-y*y);g.fill(cx-w,cy+y,cx+w+1,cy+y+1,0xff536b70);}
        for(int y=-18;y<=18;y++){int w=(int)Math.sqrt(18*18-y*y);g.fill(cx-w,cy+y,cx+w+1,cy+y+1,0xff263b45);}
        g.fill(cx-3,cy-3,cx+4,cy+4,0xffb28054);
        float t=frame.phase()*4;int quarter=(int)t;float f=t-quarter,r=Math.clamp((f-.8f)*5f,0,1);
        int dir=mirror()?-1:1;
        for(int i=0;i<4;i++){
            int station=(i+quarter)&3;
            double a=(i+quarter+r*r*(3-2*r))*Math.PI/2*dir;
            int x=cx+(int)Math.round(21*Math.sin(a)),y=cy-(int)Math.round(21*Math.cos(a));
            g.fill(x-4,y-3,x+5,y+4,0xff1f313a);g.fill(x-3,y-2,x+4,y+3,0xffbf8d62);
            if(station!=3 || f<.8f){int material=station==1?0xff75c2b8:station==2?0xffcee1d8:0xff99afb1;g.fill(x-2,y-1,x+3,y+2,material);}
        }
        g.fill(cx-5,cy-32,cx+6,cy-26,0xff74888a);g.fill(cx-4,cy+25,cx+5,cy+33,0xffbe8461);
        g.fill(cx+dir*32-2,cy-3,cx+dir*32+3,cy+4,0xff68aa9d);
        g.fill(cx-dir*32-4,cy-4,cx-dir*32+4,cy-2,0xffbd916f);g.fill(cx-dir*32-4,cy+2,cx-dir*32+4,cy+4,0xffbd916f);
        ProcessArt.text(g,text("carousel.flip"),155,78,31,0xffb4c5ba);
        ProcessIndicators.rail(g,43,90,119,frame.phase(),0xff72c7bb);
    }
    @Override Component stage(double progress){return text("carousel.station"+Math.min(3,(int)(progress*4)));}
    @Override void describeProcess(ITooltipBuilder t,double x,double y){t.add(text(keyAt(x,y)>=0?"carousel.use":"carousel.frame"));}
}
