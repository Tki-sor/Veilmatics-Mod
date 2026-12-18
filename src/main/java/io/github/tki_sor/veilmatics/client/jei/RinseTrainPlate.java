package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;
import static mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT;

import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.RinseTrains;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// Shows what each physical component does and the exact bill for one
/// four-bucket canister. These are process recipes, not crafting recipes.
final class RinseTrainPlate extends ProcessPlate {
    static MachineRecipe recipe(int columns){
        int pulses=RinseTrains.CARBON_USES;
        return card(MachineRecipe.Machine.PUMPING,columns==1?"rinse_single":"rinse_double",
                columns==1?"rinse_train.single":"rinse_train.double",
                List.of(stack(REAR,Items.CHARCOAL,1),stack(RIGHT,EMPTY_CANISTER.get(),1)),
                List.of(stack(REAR,WATERWORKS_CORE_ITEM.get(),1),stack(BOTTOM,VESSEL_CHAMBER_ITEM.get(),1),
                        stack(LEFT,VESSEL_PORT_ITEM.get(),1),stack(TOP,CARBON_FILTER_ITEM.get(),1),
                        stack(TOP,ION_COLUMN_ITEM.get(),columns),stack(FRONT,RINSE_HEAD_ITEM.get(),1)),
                List.of(stack(FRONT,RINSE_CANISTER.get(),1)),
                new ProcessStats(ProcessStats.Power.GRID_IN,RinseTrains.workJ(columns)*pulses,
                        PowerWindow.TICKS*(pulses+1),0),
                List.of(waterInput(RinseTrains.drawMb(columns)*pulses)),
                text("rinse_train.route"),text("rinse_train.energy"));
    }

    private final boolean doubleBed;
    RinseTrainPlate(MachineRecipe recipe){
        super(recipe,null,new Track(49,82,107));
        doubleBed=doubleBed(recipe);
    }
    private static boolean doubleBed(MachineRecipe r){return r.id().getPath().endsWith("rinse_double");}

    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        ProcessLayout.liquid(b,r.liquids().getFirst(),bucket,"raw_water",12,38,14,35)
                .addRichTooltipCallback(ProcessLayout.hint(text("rinse_train.water")));
        ProcessIndicators.stack(b,INPUT,r.inputs().getFirst(),45,20,text("rinse_train.charcoal"));
        ProcessIndicators.stack(b,INPUT,r.inputs().getLast(),168,20,text("rinse_train.bottle"));
        ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),168,60,text("rinse_train.out",EngineeringUnits.volume(RinseTrains.DRUM)));
        for(int i=0;i<r.kept().size();i++)ProcessIndicators.retained(b,r.kept().get(i),15+i*24,98,text("rinse_train.structure"));
    }

    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,0,204,122,INK);
        g.fill(4,16,200,88,0xff172d37);
        for(int x=9;x<201;x+=15)g.fill(x,35,x+1,78,0xff1c333d);
        g.fill(38,42,69,70,0xff4e665e);
        g.fill(37,40,71,46,0xffa37551);
        g.fill(41,48,67,67,0xff22292c);
        for(int i=0;i<3;i++)g.fill(44+i*7,51+(i%2)*3,49+i*7,56+(i%2)*3,0xff3d4745);
        int n=doubleBed(r)?2:1;
        for(int i=0;i<n;i++){
            int x=n==1?106:88+32*i;
            g.fill(x-7,39,x+8,66,0xff577782);
            g.fill(x-9,37,x+10,40,0xffa57951);
            g.fill(x-9,65,x+10,68,0xff745746);
            g.fill(x-3,43,x+4,63,0xff172d36);
        }
        g.fill(153,39,191,58,0xff3d5963);
        g.fill(162,54,179,57,0xffaa7b4f);
        g.fill(172,57,176,60,0xffaa7b4f);
    }

    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame frame){
        float phase=frame.phase();
        int total=doubleBed?2:1;
        g.fill(26,57,38,59,0xff618590);
        g.fill(70,56,155,59,0xff425761);
        g.fill(70,56,70+(int)(83*phase),58,WATER);
        for(int i=0;i<total;i++){
            int x=total==1?106:88+32*i;
            float p=Math.clamp((phase-.20f-i*.24f)*4,0,1);
            int h=(int)(p*17);
            if(h>0){
                g.fill(x-3,63-h,x+4,63,0xff327f89);
                g.fill(x-3,63-h,x+3,64-h,MINT);
            }
        }
        ProcessArt.text(g,Component.literal(EngineeringUnits.volume(RinseTrains.CARBON_USES
                *RinseTrains.drawMb(total))),29,74,54,PAPER);
        ProcessArt.text(g,rates().energy(),132,22,75,GOLD);
        ProcessArt.text(g,Component.literal(EngineeringUnits.volume(RinseTrains.DRUM)),172,78,47,MINT);
        ProcessIndicators.rail(g,49,83,107,phase,MINT);
    }

    @Override void describeProcess(ITooltipBuilder tips,double x,double y){
        final int stages=doubleBed?2:1;
        if(x<38)tips.add(text("rinse_train.water"));
        else if(x<74)tips.add(text("rinse_train.charcoal"));
        else if(x<151){
            tips.add(text("rinse_train.route"));
            tips.add(text("rinse_train.bill",EngineeringUnits.volume(RinseTrains.drawMb(stages)*RinseTrains.CARBON_USES),
                    EngineeringUnits.energy(RinseTrains.workJ(stages)*RinseTrains.CARBON_USES)));
        }else tips.add(text("rinse_train.out",EngineeringUnits.volume(RinseTrains.DRUM)));
    }
}
