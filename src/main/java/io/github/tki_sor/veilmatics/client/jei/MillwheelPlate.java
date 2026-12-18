package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.client.MillwheelPreview;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.CrankTravel;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Component counts come from the assembled specimen. No fixed wattage
/// is implied: the actual fall and downstream water level decide its yield.
final class MillwheelPlate extends ProcessPlate {
    static MachineRecipe recipe(boolean large){
        var layout=io.github.tki_sor.veilmatics.server.MillwheelPlan.sample(large);
        var counts=new java.util.LinkedHashMap<net.minecraft.world.level.block.Block,Integer>();
        layout.raw().values().forEach(state->counts.merge(state.getBlock(),1,Integer::sum));
        var kept=new java.util.ArrayList<MachineRecipe.Stack>();
        for(var block:List.of(WHEEL_BEARING.get(),WHEEL_AXLE.get(),WHEEL_SPOKE.get(),WHEEL_BUCKET.get(),WHEEL_NOZZLE.get(),WHEEL_TAILRACE.get(),WHEEL_SHAFT_END.get())){
            int n=counts.getOrDefault(block,0);if(n>0)kept.add(stack(BOTTOM,block,n));
        }
        return card(MachineRecipe.Machine.PUMPING,large?"double_wheel":"bucket_wheel",large?"wheelroom.double":"wheelroom.single",
                List.of(),kept,List.of(),ProcessStats.unpowered(110),text("wheelroom.join"),text("wheelroom.demand"));
    }

    private final MillwheelPreview exhibit;
    MillwheelPlate(MachineRecipe recipe){
        super(recipe,null,new Track(22,87,107));
        exhibit=new MillwheelPreview(recipe.id().getPath().endsWith("/double_wheel"));
    }

    static void slots(IRecipeLayoutBuilder b,MachineRecipe card,long bucket){
        for(int i=0;i<card.kept().size();i++) ProcessIndicators.retained(b,card.kept().get(i),
                9+i*26,101,text("wheelroom.part"));
    }

    static void paint(GuiGraphicsExtractor g,MachineRecipe card){
        g.fill(0,0,204,122,INK);
        g.fill(7,18,143,84,0xff182e38);
        g.fill(144,18,197,83,0xff203940);
        for(int x=12;x<=138;x+=16)g.fill(x,23,x+1,79,0xff1e363f);
        g.fill(147,61,193,62,0xff445d63);
    }

    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        exhibit.drawPanel(g,8,18,134,66,f.phase()*2);
        ProcessArt.text(g,text("wheelroom.rows",exhibit.rows()),171,24,52,PAPER);
        ProcessArt.text(g,text("wheelroom.diameter",exhibit.diameter()),171,42,52,MINT);
        ProcessArt.text(g,text("wheelroom.teeth",exhibit.singleLoad()),171,68,48,GOLD);
        ProcessIndicators.rail(g,22,88,107,f.phase(),MINT);
    }

    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        if(x<145){
            tip.add(text("wheelroom.join"));
            tip.add(text("wheelroom.demand"));
        }else{
            tip.add(text("wheelroom.single_load",exhibit.singleLoad()));
            tip.add(text("wheelroom.tooth_cost",EngineeringUnits.energy(CrankTravel.TOOTH_J)));
            tip.add(text("wheelroom.tail"));
        }
    }
}
