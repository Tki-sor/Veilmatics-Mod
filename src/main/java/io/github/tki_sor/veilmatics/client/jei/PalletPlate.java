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
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/// Two searchable operations, not two producers of the same uncharged bearing.
/// The lower lane on the finishing drawing carries the actual reusable pallet.
final class PalletPlate extends ProcessPlate {
    private final boolean finish;
    private final ItemStack empty=MACHINING_PALLET.get().getDefaultInstance(),loaded=LOADED_BEARING_PALLET.get().getDefaultInstance(),bearing=PRECISION_BEARING.get().getDefaultInstance();
    static MachineRecipe recipe(boolean finish){
        var main=stack(Port.FRONT,finish?PRECISION_BEARING.get():LOADED_BEARING_PALLET.get(),1);
        int energy=finish?WORK_J-BORE_J:BORE_J;
        return MachineRecipes.card(Machine.GEARWORK,finish?"line_pallet":"bore_pallet",finish?"pallet.finish":"pallet.rough",
            List.of(stack(Port.REAR,finish?LOADED_BEARING_PALLET.get():MACHINING_PALLET.get(),1),
                    stack(Port.TOP,finish?COPPER_STRIP.get():IRON_BLANK.get(),1)),
            List.of(stack(Port.LEFT,PRECISION_WORKS_ITEM.get(),1),stack(Port.FRONT,WORKHOLDING_BED_ITEM.get(),1),
                    stack(Port.RIGHT,finish?PROFILE_SPINDLE_ITEM.get():BORING_SLIDE_ITEM.get(),1),stack(Port.TOP,PALLET_CHANGER_ITEM.get(),1)),
            finish?List.of(main,stack(Port.REAR,MACHINING_PALLET.get(),1)):List.of(main),
            new ProcessStats(ProcessStats.Power.GRID_IN,energy,CYCLE*energy/WORK_J,0),text(finish?"pallet.return":"pallet.transfer"));
    }
    PalletPlate(MachineRecipe r){super(r,null,new Track(38,105,128),r.stats().ticks());finish=r.outputs().size()==2;}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long snapshot){
        ProcessIndicators.stack(b,INPUT,r.inputs().get(0),8,38);ProcessIndicators.stack(b,INPUT,r.inputs().get(1),8,65);
        ProcessIndicators.stack(b,OUTPUT,r.outputs().get(0),179,38);
        if(r.outputs().size()>1)ProcessIndicators.stack(b,OUTPUT,r.outputs().get(1),179,65,text("pallet.return"));
        for(int i=0;i<r.kept().size();i++)ProcessIndicators.stack(b,CRAFTING_STATION,r.kept().get(i),64+i*21,83);
    }
    static void background(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,19,204,121,0xff12232b);
        g.fill(35,57,168,61,0xff38525e);
        for(int x=38;x<167;x+=8)g.fill(x,53,x+3,59,0xff648087);
        g.fill(79,33,106,36,0xff546a72);g.fill(78,35,82,54,0xff314d58);
        if(r.outputs().size()>1){g.fill(95,72,169,74,0xff38525e);g.fill(95,72,98,68,0xff38525e);}
        CrusherGauge.socket(g,8,38,SILVER);CrusherGauge.socket(g,8,65,GOLD);CrusherGauge.socket(g,179,38,MINT);
        if(r.outputs().size()>1)CrusherGauge.socket(g,179,65,GOLD);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame frame){
        float t=frame.phase(),lead=Math.min(1,t/.27f),out=Math.clamp((t-.72f)/.28f,0,1);
        int table=38+Math.round(55*lead);int z=Math.round(7*Math.clamp(1-Math.abs(t-.5f)/.19f,0,1));
        g.fill(95,34,104,40+z,0xff7d929a);g.fill(98,40+z,101,46+z,0xffd99e69);
        if(finish&&t>.71f){g.item(bearing,93+Math.round(70*out),39);g.item(empty,93+Math.round(69*out),55+Math.round(2*out));}
        else g.item(finish||t>.6f?loaded:empty,table+Math.round(70*out),38);
        ProcessIndicators.electric(g,8,22,52,rates().power(),false);
        ProcessArt.text(g,rates().duration(),165,25,51,SILVER);ProcessIndicators.rail(g,38,105,128,t,MINT);
    }
    @Override Component stage(double t){return text(finish?t>.72?"pallet.return":"pallet.finish":t>.72?"pallet.transfer":"pallet.rough");}
    @Override void describeProcess(ITooltipBuilder b,double x,double y){
        if(ProcessIndicators.inside(x,y,34,33,134,43))b.add(text(finish?"pallet.return":"pallet.transfer"));
        else if(ProcessIndicators.inside(x,y,36,99,134,14))b.add(text("boring.energy",rates().energy()));
    }
}
