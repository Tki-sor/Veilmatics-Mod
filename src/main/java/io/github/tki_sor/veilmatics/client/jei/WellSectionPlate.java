package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.ScreenFlow;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.level.material.Fluids;

/// Both wells meet one formation. Different screen depths, not color-coded
/// machines, determine which wet gravel can supply an outlet.
final class WellSectionPlate extends ProcessPlate {
    private final boolean recharge;
    private static final String R="pumping/recharge_gallery";
    static MachineRecipe sheet(boolean inlet){
        String key=inlet?"recharge_gallery":"groundwater_gallery";
        return card(MachineRecipe.Machine.PUMPING,key,key+".title",List.of(),
                List.of(stack(REAR,inlet?WELL_RECHARGE_ITEM.get():WELL_HEAD_ITEM.get(),1),
                        stack(FRONT,WELL_SCREEN_ITEM.get(),1)),List.of(),
                ProcessStats.unpowered(inlet?ScreenFlow.PERIOD:ScreenFlow.HAND_INTERVAL),
                List.of(new MachineRecipe.Liquid(inlet?RecipeIngredientRole.INPUT:RecipeIngredientRole.OUTPUT,Fluids.WATER,ScreenFlow.EXAMPLE)),
                text(key+".rock"),text(key+".water"));
    }
    WellSectionPlate(MachineRecipe r){super(r,null,new Track(10,88,184));recharge=r.id().getPath().equals(R);}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        boolean in=r.id().getPath().equals(R);
        ProcessIndicators.retained(b,r.kept().get(0),48,20);
        ProcessIndicators.retained(b,r.kept().get(1),124,62);
        ProcessLayout.liquid(b,r.liquids().getFirst(),bucket,in?"intake":"water",in?23:73,21,11,15)
                .addRichTooltipCallback(ProcessLayout.hint(text((in?"recharge_gallery":"groundwater_gallery")+".rock")));
    }
    static void shell(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,0,204,122,INK);g.fill(4,17,200,85,0xff172c35);
        g.fill(5,38,199,42,0xff677759);g.fill(5,42,199,53,0xff726959);g.fill(5,53,199,77,0xff515959);
        g.fill(5,77,199,84,0xff3d464a);
        for(int x=6;x<195;x+=13){int y=45+(x*5%8);g.fill(x,y,x+3,y+1,0xff847765);}
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame frame){
        // Strip exposes the top quarter of the saturated rock, not an open cavern.
        int wet=recharge?50:58;
        g.fill(5,wet,199,77,0xff3d646b);
        for(int x=9;x<194;x+=9){int y=wet+2+x%8;g.fill(x,y,x+3,y+1,0xff53767a);}
        g.fill(5,wet,199,wet+1,0xff82a9a9);
        g.fill(53,38,60,58,0xff263943);g.fill(55,39,57,57,0xffb8956c);
        g.fill(118,34,126,70,0xff263943);g.fill(120,35,123,69,0xffac9375);
        g.fill(118,67,146,73,0xff273d47);
        for(int x=121;x<=143;x+=4)g.fill(x,68,x+1,72,0xff76a1a0);
        g.fill(50,54,63,57,0xff9c866d);
        if(recharge){g.fill(33,29,47,32,0xff69a1aa);g.fill(54,40,57,51,0xff6799a0);}
        else{g.fill(125,36,142,39,0xff8ba39e);g.fill(125,38,139,40,0xff446773);}
        ProcessArt.text(g,text(recharge?"recharge_gallery.bank":"groundwater_gallery.drawdown"),149,20,91,PAPER);
        ProcessArt.text(g,text("groundwater_gallery.shared"),47,66,76,0xffd8e7df);
    }
    @Override void describeProcess(ITooltipBuilder t,double x,double y){
        t.add(text((recharge?"recharge_gallery":"groundwater_gallery")+(y<58?".water":".rock")));
    }
}
