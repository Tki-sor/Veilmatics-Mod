package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.server.ResonantEtchBlock;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Follow a clamped workpiece under two real opposing lenses.
/// The moonlight has to be collected before the measured cutting time starts.
final class ResonantEngravingPlate extends ProcessPlate {
    private static final String KEY="resonant_engraving.";
    private static final int TIME=ResonantEtchBlock.STROKES*MoonCycle.STEP;
    private static Component hint(String key,Object... args){return text(KEY+key,args);}
    static MachineRecipe card(){
        return MachineRecipes.card(MachineRecipe.Machine.LUNAR,"paired_engraving",KEY+"title",
                List.of(stack(REAR,MOON_STEEL.get(),1),stack(REAR,ETCHED_CRYSTAL.get(),1)),
                List.of(stack(LEFT,RESONANT_EMITTER_ITEM.get(),2),stack(BOTTOM,RESONANT_ENGRAVER_ITEM.get(),1),
                        stack(TOP,LUNAR_APERTURE_ITEM.get(),1)),
                List.of(stack(FRONT,ARCANE_CHIP.get(),1)),
                new ProcessStats(ProcessStats.Power.MOON,ResonantEtchBlock.DOSES,TIME,0),
                hint("paired"),hint("doses",ResonantEtchBlock.DOSES),hint("stall"));
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        b.addSlot(RecipeIngredientRole.INPUT,13,48).addItemStacks(r.inputs().get(0).displayStacks());
        b.addSlot(RecipeIngredientRole.INPUT,36,48).addItemStacks(r.inputs().get(1).displayStacks());
        b.addSlot(RecipeIngredientRole.OUTPUT,173,48).addItemStacks(r.outputs().getFirst().displayStacks());
        ProcessIndicators.retained(b,r.kept().get(0),80,96,hint("paired"));
        ProcessIndicators.retained(b,r.kept().get(1),104,96,hint("stall"));
        ProcessIndicators.retained(b,r.kept().get(2),128,96,hint("doses",ResonantEtchBlock.DOSES));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,0,204,122,INK);
        g.fill(5,22,199,89,0xff14272f);
        for(int x=8;x<198;x+=14)g.fill(x,43,x+1,88,0xff233b46);
        g.fill(63,63,157,66,0xff516869);g.fill(72,73,149,77,0xff12232b);
        g.fill(76,48,87,63,0xff52695b);g.fill(133,48,144,63,0xff52695b);
        g.fill(86,52,92,58,0xffaa7e52);g.fill(128,52,134,58,0xffaa7e52);
        g.fill(100,60,120,63,0xff8c7461);g.fill(103,58,117,60,0xff486571);
    }
    ResonantEngravingPlate(MachineRecipe r){super(r,null,new Track(53,89,106));}
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        double phase=f.phase();
        if(phase>.15&&phase<.86){
            int width=(int)(8+12*Math.abs(Math.sin(phase*12)));
            g.fill(90,54,90+width,56,MINT);g.fill(129-width,54,129,56,MINT);
            int arc=104+(int)(12*phase);
            g.fill(arc,55,arc+1,60,0xffa9eef0);
        }
        io.github.tki_sor.veilmatics.client.process.ProcessArt.text(g,hint("doses",ResonantEtchBlock.DOSES),103,28,128,GOLD);
        ProcessIndicators.rail(g,53,89,106,(float)phase,MINT);
    }
    @Override Component stage(double phase){return hint(phase<.15?"clamp":phase>.86?"deliver":"mark");}
    @Override Component inspectionLabel(double phase){return stage(phase);}
    @Override void describeProcess(ITooltipBuilder t,double x,double y){
        t.add(hint("paired"));t.add(hint("stall"));
    }
}
