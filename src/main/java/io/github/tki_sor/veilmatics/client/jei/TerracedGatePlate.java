package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import java.util.*;
import mezz.jei.api.gui.builder.*;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.material.Fluids;

/// This is water retained between two real banks, not a recipe that generates water.
/// Show what sets capacity and what a gate can actually deliver to a pipe.
final class TerracedGatePlate extends ProcessPlate {
    static MachineRecipe recipe(){
        return card(MachineRecipe.Machine.PUMPING,"terrain_dam","terrain_dam.title",List.of(),
                List.of(stack(REAR,RESERVOIR_GATE_ITEM.get(),1),stack(FRONT,DAM_CREST_ITEM.get(),1),
                        stack(LEFT,DAM_INTAKE_ITEM.get(),1),stack(RIGHT,DAM_WALL_ITEM.get(),1)),List.of(),ProcessStats.unpowered(10),
                List.of(new MachineRecipe.Liquid(RecipeIngredientRole.INPUT,Fluids.WATER,288),new MachineRecipe.Liquid(RecipeIngredientRole.OUTPUT,Fluids.WATER,288)),
                text("terrain_dam.storage"),text("terrain_dam.transfer"));
    }
    TerracedGatePlate(MachineRecipe r){super(r,null,new Track(44,74,119));}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        for(int i=0;i<r.kept().size();i++)ProcessIndicators.retained(b,r.kept().get(i),34+29*i,98);
        ProcessLayout.liquid(b,r.liquids().get(0),bucket,"intake",10,35,12,24).addRichTooltipCallback(ProcessLayout.hint(text("terrain_dam.storage")));
        ProcessLayout.liquid(b,r.liquids().get(1),bucket,"outlet",182,43,12,24).addRichTooltipCallback(ProcessLayout.hint(text("terrain_dam.transfer")));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,0,204,122,INK);g.fill(3,20,201,91,0xff13242e);
        // The cut bank has two different benches and a low outlet; its
        // length is deliberately not shown as a casing recipe.
        g.fill(27,40,42,79,0xff69705e);g.fill(42,52,58,79,0xff646657);
        g.fill(58,63,76,79,0xff5d6254);g.fill(76,72,127,79,0xff565d50);
        g.fill(126,31,139,74,0xff51616a);g.fill(123,28,141,32,0xffa38565);
        g.fill(136,62,182,69,0xff435c68);g.fill(138,64,181,67,0xff1d2c35);
        g.fill(7,31,24,64,0xff2f4752);g.fill(179,39,198,71,0xff2f4752);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        float s=f.phase();int y=40+(int)(9*s);g.fill(42,y,58,52,0xff3c7380);g.fill(58,y,76,63,0xff386d7b);g.fill(76,y,127,72,0xff366b79);
        g.fill(42,y,127,y+1,0xff71aaae);int rise=(int)Math.min(7,Math.max(0,7*(s-.15f)/.35f));
        g.fill(127,42-rise,136,67-rise,0xff7a695d);g.fill(127,64-rise,136,67-rise,0xffc78c57);
        if(rise>0){int end=139+(int)(43*Math.clamp((s-.15f)/.32f,0f,1f));g.fill(135,65,end,67,0xff70a9b1);}
        ProcessArt.text(g,text("terrain_dam.banks"),75,22,94,SILVER);
        ProcessArt.text(g,text("terrain_dam.stroke"),149,78,101,PAPER);
    }
    @Override void describeProcess(ITooltipBuilder t,double x,double y){t.add(text(x<124?"terrain_dam.storage":"terrain_dam.transfer"));}
}
