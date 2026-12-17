package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.GravityWash;
import io.github.tki_sor.veilmatics.server.MagneticSeparatorBlock;
import io.github.tki_sor.veilmatics.server.RiffleBlock;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// A section through the selected hydraulic circuit. The water gauge and product
/// slots describe the same real charge; single-deck sheets never imply a rebate.
final class WashFloorPlate extends ProcessPlate {
    static MachineRecipe screen(boolean iron,boolean rich){
        var feed=iron?(rich?CRUSHED_IRON.get():Items.RAW_IRON):(rich?CRUSHED_COPPER.get():Items.RAW_COPPER);
        String id=(rich?"crushed_":"")+(iron?"iron":"copper");
        return MachineRecipes.card(MachineRecipe.Machine.MINING,"floor_"+id,"riffle."+(rich?id:id+"_ore"),
                List.of(stack(REAR,feed,1)),List.of(stack(BOTTOM,WASH_HEADWORKS.get(),1),stack(BOTTOM,GRAVITY_SCREEN.get(),1)),
                List.of(stack(FRONT,iron?Items.IRON_NUGGET:Items.COPPER_NUGGET,RiffleBlock.yieldOf(true,rich)),
                        stack(FRONT,iron?Items.COPPER_NUGGET:Items.IRON_NUGGET,RiffleBlock.yieldOf(false,rich))),
                stats(RiffleBlock.WORK_J,RiffleBlock.CYCLE),List.of(MachineRecipes.waterInput(RiffleBlock.WASH_MB)),text("wash_floor.single"));
    }
    static MachineRecipe magnetic(){
        return MachineRecipes.card(MachineRecipe.Machine.MINING,"floor_magnetic","magnet.split",List.of(stack(REAR,Items.SAND,MagneticSeparatorBlock.GRAINS)),
                List.of(stack(BOTTOM,WASH_HEADWORKS.get(),1),stack(BOTTOM,MAGNETIC_DRUM.get(),1)),
                List.of(stack(FRONT,Items.REDSTONE,1),stack(FRONT,Items.CALCITE,1)),stats(MagneticSeparatorBlock.WORK_J,MagneticSeparatorBlock.CYCLE),
                List.of(MachineRecipes.waterInput(MagneticSeparatorBlock.WASH_MB)),text("wash_floor.single"));
    }
    static MachineRecipe cascade(){
        int split=RiffleBlock.yieldOf(true,true)+RiffleBlock.yieldOf(false,true);
        return MachineRecipes.card(MachineRecipe.Machine.MINING,"floor_cascade","wash_floor.cascade",
                List.of(stack(REAR,CRUSHED_COPPER.get(),1),stack(REAR,CRUSHED_IRON.get(),1),stack(REAR,Items.SAND,MagneticSeparatorBlock.GRAINS)),
                List.of(stack(BOTTOM,WASH_HEADWORKS.get(),1),stack(BOTTOM,GRAVITY_SCREEN.get(),2),stack(BOTTOM,WASH_FLUME.get(),2),stack(BOTTOM,MAGNETIC_DRUM.get(),1)),
                List.of(stack(FRONT,Items.COPPER_NUGGET,split),stack(FRONT,Items.IRON_NUGGET,split),stack(FRONT,Items.REDSTONE,1),stack(FRONT,Items.CALCITE,1)),
                stats(2*RiffleBlock.WORK_J+MagneticSeparatorBlock.WORK_J,Math.max(RiffleBlock.CYCLE,MagneticSeparatorBlock.CYCLE)),
                List.of(MachineRecipes.waterInput(GravityWash.streamVolume(Math.max(RiffleBlock.WASH_MB,MagneticSeparatorBlock.WASH_MB),3))),text("wash_floor.feed"));
    }
    private static ProcessStats stats(int work,int ticks){return new ProcessStats(ProcessStats.Power.GRID_IN,work,ticks,0);}
    private final boolean cascade,drum;private final Component dose;
    WashFloorPlate(MachineRecipe r){
        super(r,null,new Track(96,110,77));cascade=r.inputs().size()>1;drum=r.id().getPath().endsWith("magnetic");
        dose=Component.literal(EngineeringUnits.volume(r.liquids().getFirst().millibuckets()));
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        for(int i=0;i<r.inputs().size();i++)ProcessIndicators.stack(b,INPUT,r.inputs().get(i),5,i*21+24);
        for(int i=0;i<r.outputs().size();i++)ProcessIndicators.stack(b,OUTPUT,r.outputs().get(i),183,i*18+23);
        for(int i=0;i<r.kept().size();i++)ProcessIndicators.retained(b,r.kept().get(i),5+i*21,99,text("wash_floor.parts"));
        ProcessLayout.liquid(b,r.liquids().getFirst(),bucket,"wash_floor.inlet",27,23,10,30).addRichTooltipCallback(ProcessLayout.hint(text("wash_floor.drop")));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(25,21,39,55,INK);g.fill(38,25,52,27,0xff657a82);
        if(r.inputs().size()>1){
            int[] xs={49,90,131},ys={34,52,70};
            for(int k=0;k<2;k++){g.fill(xs[k]+30,ys[k]+7,xs[k+1]+3,ys[k]+10,0xff375664);
                g.fill(xs[k+1]-3,ys[k]+8,xs[k+1]+2,ys[k+1]+8,0xff375664);}
        }
    }
    private static void tray(GuiGraphicsExtractor g,int x,int y,boolean drum,float phase){
        int dy=!drum&&phase<.4f&&((int)(phase*40)&1)==1?1:0;
        g.fill(x,y+9,x+32,y+12,0xff48636b);g.fill(x+2,y+12,x+5,y+16,0xff45575b);
        g.fill(x+27,y+12,x+30,y+16,0xff45575b);
        g.fill(x+2,y+4,x+31,y+8,0xff214b5c);g.fill(x+3,y+4,x+29,y+5,0xff65b3ba);
        if(drum){g.fill(x+8,y-3,x+23,y+5,0xff507078);g.fill(x+11,y-5,x+20,y+7,0xff61858a);
            int tooth=x+9+((int)(phase*40)%12);g.fill(tooth,y-2,tooth+2,y+4,0xffb97e55);}
        else for(int i=0;i<4;i++)g.fill(x+4+i*7,y+4+dy,x+6+i*7,y+8+dy,0xffb08a65);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        if(cascade){tray(g,49,34,false,f.phase());tray(g,90,52,false,f.phase());tray(g,131,70,true,f.phase());
            for(int i=0;i<2;i++){int x=86+41*i,y=42+18*i;int d=(int)(f.phase()*27)%16;g.fill(x,y+d,x+2,y+d+3,WATER);}
        }else tray(g,86,52,drum,f.phase());
        ProcessArt.text(g,dose,42,56,43,WATER);ProcessArt.text(g,rates().energy(),112,91,44,GOLD);
        ProcessArt.text(g,rates().duration(),155,91,43,PAPER);ProcessIndicators.rail(g,96,110,77,f.phase(),MINT);
    }
    @Override void describeProcess(ITooltipBuilder t,double x,double y){
        if(x>39&&x<178&&y>20&&y<90)t.add(text(cascade?"wash_floor.drop":"wash_floor.single"));
        if(x>85&&x<178&&y>85&&y<104)t.add(text("wash_floor.work",rates().energy(),rates().duration()));
    }
}
