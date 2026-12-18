package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;
import static mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT;

import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/// The etching hall's independent dry wing has no coolant, rinse or fluid slots.
final class DryLaminationPlate extends ProcessPlate {
    DryLaminationPlate(MachineRecipe r){super(r,null,new Track(54,91,100));}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        for(int i=0;i<r.inputs().size();i++)b.addSlot(INPUT,13,31+i*24).addItemStacks(r.inputs().get(i).displayStacks());
        b.addSlot(OUTPUT,174,54).addItemStacks(r.outputs().getFirst().displayStacks());
        for(int i=0;i<r.kept().size();i++)ProcessIndicators.retained(b,r.kept().get(i),82+i*24,98,text("etching_hall.dry_layout"));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,0,204,122,INK);
        g.fill(6,21,198,88,0xff172b32);
        g.fill(60,76,156,80,0xff455f67);
        g.fill(71,66,147,75,0xff344b52);
        g.fill(87,35,129,42,0xff4c615d);
        g.fill(88,41,95,73,0xff856c58);g.fill(121,41,128,73,0xff856c58);
        g.fill(97,64,119,67,0xff8f805a);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        float phase=f.phase();
        int y=44+Math.round(12*(f.ramp(.27,.44)-f.ramp(.62,.76)));
        g.fill(105,40,111,y+6,0xffc09b6d);
        g.fill(100,y+5,116,y+10,0xff65828a);
        if(phase>.4f&&phase<.67f)g.fill(101,62,115,65,MINT);
        if(phase>.73f){
            int x=110+Math.round(45*f.ramp(.73,1));
            g.fill(x,67,x+8,70,0xff6c986b);
            g.fill(x+2,67,x+6,68,0xffc2a76e);
        }
        ProcessArt.text(g,rates().energy(),105,27,76,GOLD);
        ProcessIndicators.rail(g,54,91,100,phase,MINT);
    }
    @Override void describeProcess(ITooltipBuilder t,double x,double y){t.add(text("etching_hall.dry_layout"));}
}
