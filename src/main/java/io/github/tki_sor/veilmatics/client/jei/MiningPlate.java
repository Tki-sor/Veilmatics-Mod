package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.jei.ProcessPreview.Switch;
import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import io.github.tki_sor.veilmatics.simulation.MineCycle;

/// An editable geological sample only. Actual grade and reserves never travel
/// to a client that has not sampled a deposit.
final class MiningPlate extends ProcessPlate {
    private static final List<ServiceTag> IRON = List.of(Route.REFINE_IRON.at(118,23));
    private static final List<ServiceTag> COPPER = List.of(Route.REFINE_COPPER.at(118,23));
    private final boolean sorted, iron;
    MiningPlate(MachineRecipe recipe) {
        super(recipe,new Modes("solo","twin"),new Track(140,108,53));
        sorted = recipe.kept().size() == 2;
        iron = recipe.id().getPath().endsWith("_iron");
    }
    static void slots(IRecipeLayoutBuilder builder,MachineRecipe recipe,long bucket) {
        retained(builder,recipe.kept().getFirst(),14,29,text("mine.floor"));
        if (recipe.kept().size()>1) retained(builder,recipe.kept().get(1),13,59,text("mine.separate"));
        for (int i=0; i<recipe.outputs().size(); i++) stack(builder,OUTPUT,recipe.outputs().get(i),173,34+31*i);
    }
    int grade() { return preview().setting(0,2); }
    int remaining() { return preview().setting(1,384); }
    void selectMine(int grade,int remaining) {
        preview().settingAt(0,Math.clamp(grade,1,MineCycle.MAX_GRADE));
        preview().settingAt(1,Math.clamp(remaining,0,768));
    }
    @Override List<ServiceTag> tags() { return sorted ? List.of() : iron ? IRON : COPPER; }
    @Override boolean regulator(double x,double y) { return inside(x,y,5,92,122,28); }
    @Override void adjust(double x,double y) { selectMine(grade(),(int) Math.round((x-8)*768/116)); }
    @Override Switch switchAt(double x,double y) {
        return inside(x,y,84,26,34,23) ? Switch.GRADE : Switch.NONE;
    }
    @Override void operate(Switch key) { selectMine(grade()%MineCycle.MAX_GRADE+1,remaining()); }
    @Override boolean stalled() { return remaining() == 0; }
    @Override int loadPercent() { return stalled()?0:100; }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame frame) {
        MineCycle trial = new MineCycle(grade(),remaining());
        float p = stalled()?0:frame.phase();
        int depth = Math.round(46 * (1 - Math.abs(2*p-1)));
        int x = 64;
        if (upgraded()) {
            g.fill(102,53,114,88,INK);
            g.fill(106,53,109,88,SILVER);
            g.fill(102,83,114,89,GOLD);
        }
        g.fill(x+3,39,x+5,43+depth,SILVER);
        g.fill(x-3,41+depth,x+11,48+depth,INK);
        g.fill(x-1,42+depth,x+9,47+depth,0xFF667786);
        if (p>=.5) for(int k=0; k<trial.batchSize();k++) g.fill(x+3*k,42+depth,x+2+3*k,45+depth,iron?PAPER:GOLD);
        ProcessArt.text(g,text("mine.grade",grade()),99,35,35,highlighting(Switch.GRADE)?PAPER:GOLD);
        ProcessArt.text(g,text("mine.remaining",remaining()),36,97,58,SILVER);
        rail(g,8,111,116,remaining()/768f,iron?PAPER:GOLD);
        ProcessArt.text(g,Component.literal("×"+(sorted?trial.mainNuggets():trial.batchSize())),151,38,29,MINT);
        if (sorted) ProcessArt.text(g,Component.literal("×"+trial.secondaryNuggets()),151,68,29,GOLD);
        electric(g,133,24,46,stalled()?ZERO:rates().power(),false);
        ProcessArt.text(g,stalled()?text("mine.ends"):rates().duration(),167,92,52,stalled()?RED:PAPER);
        rail(g,140,108,53,p,GOLD);
    }
    @Override void describeMode(ITooltipBuilder tip,boolean rear,Ratings readings) {
        tip.add(text("mine.pair",MineCycle.shafts(rear)));
    }
    @Override void describeProcess(ITooltipBuilder tip,double x,double y) {
        if (regulator(x,y) || switchAt(x,y) == Switch.GRADE) {
            tip.add(text("mine.how"));
            tip.add(text("mine.tail",new MineCycle(grade(),remaining()).batchesLeft()));
        }
    }
}
