package io.github.tki_sor.veilmatics.client.jei;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.server.CenterLathe;
import io.github.tki_sor.veilmatics.client.LatheCutaway;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
/// The whole upper store is visibly separate from the side fitting line. Only
/// the three real blanks are drawn moving into the chuck; the source is finite.
final class StockRoomPlate extends ProcessPlate{
    private final LatheCutaway leftBay=new LatheCutaway(true,true),rightBay=new LatheCutaway(false,true);
    static MachineRecipe card(){
        return MachineRecipes.card(MachineRecipe.Machine.GEARWORK,"bar_magazine_cell","bar_gallery.title",
            List.of(stack(MachineRecipe.Port.REAR,SHAFT_ITEM.get(),3),stack(MachineRecipe.Port.LEFT,STEEL_PLATE.get(),2)),
            List.of(stack(MachineRecipe.Port.REAR, BAR_FEED_CRADLE_ITEM.get(),4),stack(MachineRecipe.Port.TOP,BAR_FEED_SLIDE_ITEM.get(),1),stack(MachineRecipe.Port.LEFT,BAR_TURN_RACK_ITEM.get(),1),stack(MachineRecipe.Port.RIGHT,TURNING_HEADSTOCK_ITEM.get(),1),stack(MachineRecipe.Port.RIGHT,DEMAND_FEEDER_ITEM.get(),2)),
            List.of(stack(MachineRecipe.Port.FRONT,WHEEL_AXLE_ITEM.get(),1)),new ProcessStats(ProcessStats.Power.GRID_IN,CenterLathe.cut(CenterLathe.HEAVY),CenterLathe.cut(CenterLathe.HEAVY)/100,0),text("bar_gallery.note"));
    }
    StockRoomPlate(MachineRecipe r){super(r,null,new Track(39,106,125),r.stats().ticks());}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long q){
        ProcessIndicators.stack(b,INPUT,r.inputs().get(0),5,39);ProcessIndicators.stack(b,INPUT,r.inputs().get(1),5,72);ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),180,60);
        for(int i=0;i<5;i++)ProcessIndicators.stack(b,CRAFTING_STATION,r.kept().get(i),53+20*i,116);
    }
    static void background(GuiGraphicsExtractor g,MachineRecipe r){g.fill(0,19,204,120,0xff12262d);g.fill(25,69,174,71,0xff44575d);}
    private boolean open(){return preview().setting(0,0)==0;}
    private boolean left(){return preview().setting(1,0)==0;}
    @Override int keyAt(double x,double y){
        if(ProcessIndicators.inside(x,y,147,21,34,14))return 0;
        if(ProcessIndicators.inside(x,y,91,21,52,14))return 1;
        return -1;
    }
    @Override void pressKey(int k){
        if(k==0){preview().settingAt(0,open()?1:0);preview().load(open()?100:0,now());}
        else preview().settingAt(1,left()?1:0);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        float t=open()?f.phase():0;
        var frame=new ScreenRectangle(25,35,154,67);
        float ticks=105+f.phase()*stats.ticks();
        if(f.phase()<.32f)ticks=f.phase()*105/.32f;
        else ticks=105+(f.phase()-.32f)*stats.ticks()/.68f;
        (left()?leftBay:rightBay).submit(g,frame,left()?0:38,ticks,open());
        ProcessIndicators.electric(g,8,22,45,rates().power(),false);
        io.github.tki_sor.veilmatics.client.process.ProcessArt.text(g,rates().duration(),69,22,35,SILVER);
        io.github.tki_sor.veilmatics.client.process.ProcessArt.text(g,text(left()?"bar_gallery.infeed_left":"bar_gallery.infeed_right"),115,22,52,SILVER);
        io.github.tki_sor.veilmatics.client.process.ProcessArt.text(g,text(open()?"bar_gallery.aperture":"bar_gallery.covered"),164,22,35,open()?MINT:GOLD);
        ProcessIndicators.rail(g,39,106,125,t,open()?MINT:GOLD);
    }
    @Override Component stage(double t){return text(!open()?"bar_gallery.blocked":t<.32?"bar_gallery.feeding":"bar_gallery.cut");}
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        if(keyAt(x,y)==0)tip.add(text("bar_gallery.clear"));
        else if(keyAt(x,y)==1)tip.add(text("bar_gallery.switch_infeed"));
        else if(ProcessIndicators.inside(x,y,26,36,152,67))tip.add(text("bar_gallery.note"));
    }
}
