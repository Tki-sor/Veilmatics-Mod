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
import java.util.List;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// Show the indexed copper channels, then the fitted outlet and drive circuit.
final class RotaryPlate extends ProcessPlate {
    static MachineRecipe recipe(){
        return MachineRecipes.card(Machine.GEARWORK,"pump_rotor","rotary.title",
            List.of(stack(Port.LEFT,Items.COPPER_INGOT,2),stack(Port.TOP,SHAFT_ITEM.get(),1),
                    stack(Port.RIGHT,FLUID_PIPE_ITEM.get(),1),stack(Port.REAR,CONTROL_CIRCUIT.get(),1)),
            List.of(stack(Port.LEFT,PRECISION_WORKS_ITEM.get(),1),stack(Port.FRONT,ROTARY_FIXTURE_ITEM.get(),1),stack(Port.RIGHT,PROFILE_SPINDLE_ITEM.get(),1)),
            List.of(stack(Port.FRONT,VESSEL_IMPELLER_ITEM.get(),1)),
            new ProcessStats(ProcessStats.Power.GRID_IN,PUMP_J,PUMP_TICKS,0),text("rotary.use"));
    }
    RotaryPlate(MachineRecipe r){super(r,null,new Track(44,104,114),PUMP_TICKS);}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long v){
        for(int i=0;i<4;i++)ProcessIndicators.stack(b,INPUT,r.inputs().get(i),8+21*(i%2),40+24*(i/2));
        for(int i=0;i<3;i++)ProcessIndicators.stack(b,CRAFTING_STATION,r.kept().get(i),73+21*i,79,text("rotary.use"));
        ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),177,52);
    }
    static void background(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,19,204,120,0xff152a32);
        for(int i=0;i<4;i++)CrusherGauge.socket(g,8+21*(i%2),40+24*(i/2),SILVER);
        for(int i=0;i<3;i++)CrusherGauge.socket(g,73+21*i,79,GOLD);
        CrusherGauge.socket(g,177,52,MINT);
        g.fill(79,44,120,72,0xff354f58);g.fill(84,39,115,76,0xff354f58);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        float t=f.phase(),a=(float)(Math.TAU*Math.min(1,2*t));
        for(int i=0;i<4;i++){
            float u=(float)(a+i*Math.PI*.5);int x=99+Math.round((float)Math.cos(u)*10),y=57+Math.round((float)Math.sin(u)*8);
            g.fill(x-3,y-3,x+4,y+4,0xffbf8c5c);g.fill(x-2,y-3,x+4,y-1,0xffd7aa76);
        }
        g.fill(96,53,104,62,0xff9faeb0);g.fill(98,55,102,60,0xff38545b);
        if(t>=.5f){
            int shift=Math.round((1-t)*14);
            g.fill(113+shift,53,128+shift,59,0xff789796);g.fill(121+shift,51,125+shift,61,0xffa27752);
            g.fill(83,36-shift,91,43-shift,0xff6c998a);
        }
        ProcessIndicators.electric(g,8,22,56,rates().power(),false);
        io.github.tki_sor.veilmatics.client.process.ProcessArt.text(g,rates().duration(),168,28,53,SILVER);
        ProcessIndicators.rail(g,44,104,114,t,MINT);
    }
    @Override Component stage(double t){return text(t<.5?"rotary.cut":"rotary.fit");}
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        if(ProcessIndicators.inside(x,y,60,35,95,39))tip.add(text("rotary.use"));
        if(ProcessIndicators.inside(x,y,44,99,114,15))tip.add(text("rotary.energy",rates().energy()));
    }
}
