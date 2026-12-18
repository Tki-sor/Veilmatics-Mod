package io.github.tki_sor.veilmatics.client.jei;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.QuarryLedger;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/// A side elevation of two real wheels and their marked rock face, not a
/// machine inventory slot. Numbers describe the first exposed cut only.
final class QuarryStonePlate extends ProcessPlate{
    static List<MachineRecipe> recipes(){return QuarryLedger.materials().stream().map(m->
        new MachineRecipe(Machine.STONE_WIRE.recipeId(m.id()),text(m.wet()?"stone_wire.wet_cut":"stone_wire.cut",new ItemStack(m.block()).getHoverName()),
            List.of(stack(Port.BOTTOM,m.block(),1)),m.wet()?List.of(stack(Port.LEFT,WIRE_SAW_DRIVE.get(),1),stack(Port.TOP,QUARRY_SHEAVE.get(),2),stack(Port.RIGHT,QUARRY_WATER_BOX.get(),2)):List.of(stack(Port.LEFT,WIRE_SAW_DRIVE.get(),1),stack(Port.TOP,QUARRY_SHEAVE.get(),2)),List.of(stack(Port.FRONT,m.item(),m.count())),
            List.of(text("stone_wire.survey"),text("stone_wire.depth")),new ProcessStats(ProcessStats.Power.GRID_IN,m.energy(),m.ticks(),0),m.wet()?List.of(MachineRecipes.waterInput(2*io.github.tki_sor.veilmatics.server.QuarryCoolant.DOSE)):List.of())).toList();}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        ProcessIndicators.stack(b,INPUT,r.inputs().getFirst(),9,55,text("stone_wire.face"));
        ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),177,57,text("stone_wire.out"));
        if(!r.liquids().isEmpty())ProcessLayout.liquid(b,r.liquids().getFirst(),bucket,"stone_wire.wet_feed",34,48,10,25).addRichTooltipCallback(ProcessLayout.hint(text("stone_wire.wet_feed")));
        for(int i=0;i<r.kept().size();i++)ProcessIndicators.retained(b,r.kept().get(i),8+i*18,99,text("stone_wire.survey"));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(28,64,51,65,0xff56646a);g.fill(150,66,174,67,0xff946c51);
        g.fill(57,43,65,80,0xff344a51);g.fill(137,43,145,80,0xff344a51);
    }
    private final Component energy,time;
    QuarryStonePlate(MachineRecipe r){super(r,null,new Track(110,110,75));var s=r.stats().readAt(r.stats().ticks());
        energy=Component.literal(s.energy());time=Component.literal(s.duration());}
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        float t=f.phase();int start=64,end=137,bottom=50+(int)(14*Math.min(t*1.4f,1)),x=68+(int)(65*t);
        for(int i=0;i<5;i++){int left=67+14*i;g.fill(left,58,left+13,75,0xff6a6d68);g.fill(left,58,left+13,60,0xff999b8e);
            g.fill(left,76,left+13,83,0xff435059);if(left+7<x){g.fill(left,58,left+13,64,0xff23363e);g.fill(left,64,left+13,65,0xff998776);}}
        g.fill(start,44,end,45,0xff849594);g.fill(start,44,start+1,bottom,0xffbd986b);g.fill(end-1,44,end,bottom,0xffbd986b);
        g.fill(start,bottom,end,bottom+1,0xffcfba94);for(int i=0;i<11;i++){int k=start+(i*7+(int)(t*27))%73;g.fill(k,bottom-1,k+2,bottom+2,0xffae8662);}
        for(int q:new int[]{start,end}){g.fill(q-4,42,q+4,48,0xff647678);g.fill(q-2,43,q+2,47,0xffb78960);}
        ProcessArt.text(g,energy,78,91,54,SILVER);ProcessArt.text(g,time,148,91,47,SILVER);ProcessIndicators.rail(g,110,110,75,t,MINT);
    }
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){if(x>=50&&x<=154&&y>=32&&y<=85)tip.add(text("stone_wire.depth"));}
}
