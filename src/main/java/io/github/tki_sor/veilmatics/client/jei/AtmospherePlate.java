package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.DewCycle;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.material.Fluids;

/// Two cutaways use the same physical bank. Only the sampled air changes.
final class AtmospherePlate extends ProcessPlate {
    static MachineRecipe recipe(boolean wet){
        int grade=wet?DewCycle.WET:DewCycle.DRY;
        int water=DewCycle.possible(grade,3,1);
        return card(MachineRecipe.Machine.PUMPING,wet?"dew_jungle":"dew_desert",wet?"dew.jungle":"dew.desert",List.of(),
                List.of(stack(REAR,DEW_CHILLER_ITEM.get(),1),stack(LEFT,DEW_COIL_ITEM.get(),1),stack(FRONT,VESSEL_PORT_ITEM.get(),1)),List.of(),
                new ProcessStats(ProcessStats.Power.GRID_IN,water*DewCycle.cost(grade),DewCycle.PERIOD,0),
                List.of(new MachineRecipe.Liquid(RecipeIngredientRole.OUTPUT,Fluids.WATER,water)),text("dew.air"),text("dew.bank"),text("dew.power"));
    }
    private final boolean humid;
    AtmospherePlate(MachineRecipe r){super(r,null,new Track(42,84,117));humid=r.id().getPath().endsWith("jungle");}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        for(int i=0;i<3;i++)retained(b,r.kept().get(i),12+24*i,97);
        ProcessLayout.liquid(b,r.liquids().getFirst(),bucket,"product",170,35,15,32).addRichTooltipCallback(ProcessLayout.hint(text("dew.bank")));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,0,204,122,INK);g.fill(4,17,200,82,0xff172e36);
        g.fill(81,30,135,62,0xff10232c);
        for(int i=0;i<5;i++){int x=86+9*i;g.fill(x,32,x+4,60,0xff7c8f8a);g.fill(x+3,33,x+5,59,0xff526c69);}
        g.fill(81,34,135,37,0xffa07450);g.fill(81,57,135,60,0xffae7954);
        g.fill(81,68,139,71,0xff78979b);g.fill(136,65,141,70,0xff78979b);g.fill(139,63,169,66,0xff577f87);
        g.fill(167,31,188,70,0xff3b5962);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        int grade=humid?DewCycle.WET:DewCycle.DRY;
        ProcessArt.text(g,text(humid?"dew.rain_air":"dew.desert_air"),36,22,62,humid?MINT:GOLD);
        float t=f.phase();
        for(int j=0;j<(humid?4:2);j++){
            int b=18+(int)((t*1.25f+j*.27f)%1*60);int y=41+5*j;
            g.fill(b,y,b+10,y+1,humid?0xff75a9af:0xffac967b);g.fill(b+9,y-1,b+12,y,humid?0xff75a9af:0xffac967b);
        }
        for(int j=0;j<(humid?5:1);j++){
            int x=88+9*j;int h=(int)(((t+j*.24f)%1)*12);
            g.fill(x,54+h,x+2,56+h,0xff83b9c3);
        }
        ProcessArt.text(g,text("dew.work",DewCycle.cost(grade)),36,66,65,SILVER);
        ProcessArt.text(g,rates().power(),139,98,107,GOLD);
        ProcessArt.text(g,Component.literal(DewCycle.possible(grade,3,1)*2+" mB/s"),167,75,68,MINT);
    }
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){tip.add(text(x<80?"dew.air":y>88?"dew.power":"dew.bank"));}
}
