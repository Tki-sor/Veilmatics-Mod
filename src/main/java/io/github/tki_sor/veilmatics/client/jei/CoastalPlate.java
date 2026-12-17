package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.DistillationBody;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.material.Fluids;

/// The salt-bearing feed and reject are real marine sites, not JEI's freshwater fluid.
/// Only the deliverable product is indexed as water. A second effect reduces the same batch's heat bill.
final class CoastalPlate extends ProcessPlate{
    static MachineRecipe recipe(int n){
        return card(MachineRecipe.Machine.PUMPING,n==1?"coast_single":"coast_cascade",n==1?"coast.single":"coast.cascade",
            List.of(), List.of(stack(REAR,COASTAL_STILL_ITEM.get(),1),stack(LEFT,FLASH_VESSEL_ITEM.get(),n),
            stack(RIGHT,DISTILLER_BUNDLE_ITEM.get(),n),stack(FRONT,DESAL_PORT_ITEM.get(),3)),List.of(),
            ProcessStats.unpowered(10),List.of(new MachineRecipe.Liquid(RecipeIngredientRole.OUTPUT,Fluids.WATER,200)),text("coast.shore"),text("coast.train"));
    }
    CoastalPlate(MachineRecipe r){super(r,null,new Track(48,71,111));}
    private static int stages(MachineRecipe r){return r.id().getPath().endsWith("cascade")?2:1;}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        for(int i=0;i<4;i++)retained(b,r.kept().get(i),13+24*i,96);
        ProcessLayout.liquid(b,r.liquids().getFirst(),bucket,"fresh",175,31,14,32)
            .addRichTooltipCallback(ProcessLayout.hint(text("coast.fresh")));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,0,204,122,INK);g.fill(4,22,200,89,0xff152b34);g.fill(7,37,39,69,0xff1b5464);
        int stages=stages(r);
        for(int i=0;i<stages;i++){int x=stages==1?85:64+51*i;
            g.fill(x-14,36,x+13,67,0xff526974);g.fill(x-12,39,x+11,64,0xff182b35);
            for(int j=0;j<3;j++){g.fill(x+9,42+j*5,x+18,44+j*5,0xff88623f);}
        }
        g.fill(39,56,stages==1?71:50,59,0xff598193);g.fill(169,29,192,66,0xff263f48);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        int stages=stages(recipe);float phase=f.phase();
        for(int i=0;i<stages;i++){int x=stages==1?85:64+51*i;float p=(phase+1-i*.19f)%1;
            int h=8+(int)(p*10);g.fill(x-10,62-h,x+8,62,0xff3f8a94);g.fill(x-10,62-h,x+8,63-h,MINT);
            int k=(int)(12*p);g.fill(x-4,45-k/2,x-2,47-k/2,SILVER);
            int end=i==stages-1?168:x+37;g.fill(x+19,52,end,54,0xff4b646c);
            int trace=(int)((end-x-19)*phase);g.fill(x+19,52,x+19+trace,54,i+1==stages?WATER:GOLD);
        }
        ProcessArt.text(g,text("coast.intake"),25,25,38,WATER);
        ProcessArt.text(g,Component.literal("250 mB"),24,45,31,PAPER);
        ProcessArt.text(g,text("coast.reject"),48,76,85,SILVER);
        ProcessArt.text(g,text("coast.heat",EngineeringUnits.energy(DistillationBody.heatCost(stages))),134,76,110,GOLD);
        ProcessArt.text(g,Component.literal("200 mB"),182,68,39,WATER);
        g.fill(49,71,49+(int)(110*phase),72,WATER);
    }
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        tip.add(text(x<49?"coast.shore":x>164?"coast.fresh":"coast.train"));
    }
}
