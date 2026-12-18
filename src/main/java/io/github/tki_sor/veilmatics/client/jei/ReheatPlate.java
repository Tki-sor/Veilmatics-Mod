package io.github.tki_sor.veilmatics.client.jei;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.ReheatPreview;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.ReheatPlan;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
final class ReheatPlate extends ProcessPlate{
    static MachineRecipe recipe(boolean broad){return recipe(broad,false);}
    static MachineRecipe recipe(boolean broad,boolean tiered){var p=ReheatPlan.show(broad,tiered);
        return card(MachineRecipe.Machine.PRESS,tiered?"reheat_tower":broad?"reheat_ring":"reheat_shaft",tiered?"reheat.tower":broad?"reheat.wide":"reheat.narrow",
        List.of(stack(REAR,broad?FORGED_RING.get():STEPPED_SHAFT.get(),1)),List.of(stack(TOP,tiered?HEARTH_LIFT_ITEM.get():HEARTH_CHARGER_ITEM.get(),1),stack(BOTTOM,QUENCH_HOOK_ITEM.get(),1)),
        List.of(stack(FRONT,broad?HARDENED_RACE.get():HARDENED_MANDREL.get(),1)),new ProcessStats(ProcessStats.Power.GRID_IN,p.travel()+p.lift(),p.ticks(),0),
        List.of(new MachineRecipe.Liquid(INPUT,Fluids.WATER,p.water())),text("reheat.flow"),text(tiered?"reheat.levels":"reheat.layout"));
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe c,long bucket){
        ProcessIndicators.stack(b,INPUT,c.inputs().getFirst(),5,25);ProcessIndicators.stack(b,OUTPUT,c.outputs().getFirst(),180,44);
        ProcessIndicators.retained(b,c.kept().get(0),6,95,text("reheat.flow"));ProcessIndicators.retained(b,c.kept().get(1),27,99,text("quench.raise"));
        b.addSlot(INPUT,6,45).add(Items.CHARCOAL.getDefaultInstance()).add(Items.COAL.getDefaultInstance()).addRichTooltipCallback(ProcessLayout.hint(text("reheat.fuel")));
        var w=c.liquids().getFirst();b.addSlot(w.role(),7,67).setFluidRenderer(bucket,false,13,21).add(w.fluid(),bucket*w.millibuckets()/1000);
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe c){g.fill(0,0,204,122,INK);g.fill(29,10,176,87,0xff182c35);g.fill(4,89,23,90,WATER);g.fill(179,64,198,65,MINT);}
    private final ReheatPreview view;
    ReheatPlate(MachineRecipe c){super(c,null,new Track(36,89,129));boolean up=c.id().getPath().endsWith("/reheat_tower");view=new ReheatPreview(up||c.id().getPath().endsWith("/reheat_ring"),up);}
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){var p=view.furnace();view.panel(g,29,10,145,77,f.phase());ProcessIndicators.rail(g,37,89,128,f.phase(),GOLD);
        ProcessArt.text(g,text("reheat.bill",EngineeringUnits.energy(p.travel()),EngineeringUnits.energy(p.lift())),125,105,147,PAPER);}
    @Override void describeProcess(ITooltipBuilder t,double x,double y){t.add(text("reheat.flow"));t.add(text(view.furnace().tiered()?"reheat.levels":"reheat.layout"));t.add(text("reheat.fuel"));}
}
