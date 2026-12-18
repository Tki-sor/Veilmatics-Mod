package io.github.tki_sor.veilmatics.client.jei;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.SheetRollPreview;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.BendingMillPlan;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
final class SheetRollPlate extends ProcessPlate {
    static MachineRecipe recipe(boolean broad){
        var d=BendingMillPlan.exhibit(broad).die();int n=d.width();
        return card(MachineRecipe.Machine.ROLLING,broad?"curved_sheet":"closed_sleeve",broad?"bending.panel":"bending.sleeve",
            List.of(stack(REAR,STEEL_PLATE.get(),n)),List.of(stack(BOTTOM,ROLL_BENDER_ITEM.get(),1)),
            List.of(stack(FRONT,broad?CURVED_STEEL_PANEL.get():ROLLED_STEEL_SLEEVE.get(),n)),
            new ProcessStats(ProcessStats.Power.GRID_IN,d.price()*n,10*((d.price()+399)/400),0),text("bending.span"),text("bending.depth"));
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe c,long bucket){
        ProcessIndicators.stack(b,INPUT,c.inputs().getFirst(),7,47);
        ProcessIndicators.stack(b,OUTPUT,c.outputs().getFirst(),180,47);
        ProcessIndicators.retained(b,c.kept().getFirst(),9,96,text("bending.width"));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe c){
        g.fill(0,0,204,122,INK);g.fill(28,16,176,88,0xff192e36);
        for(int x=33;x<175;x+=12)g.fill(x,78,x+1,81,0xff364950);
        g.fill(3,65,24,66,GOLD);g.fill(179,65,200,66,MINT);
    }
    private final SheetRollPreview exhibit;
    SheetRollPlate(MachineRecipe c){super(c,null,new Track(40,90,119));exhibit=new SheetRollPreview(c.id().getPath().endsWith("/curved_sheet"));}
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        var die=exhibit.die();exhibit.panel(g,29,17,145,68,f.phase());ProcessIndicators.rail(g,40,89,119,f.phase(),MINT);
        ProcessArt.text(g,text("bending.dim",die.span(),die.width()),69,104,77,PAPER);
        var rd=recipe.stats().readAt(recipe.stats().ticks());ProcessArt.text(g,net.minecraft.network.chat.Component.literal(rd.power()+"  "+rd.duration()),153,104,83,GOLD);
    }
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){tip.add(text("bending.span"));tip.add(text("bending.depth"));
        tip.add(text("bending.paid",EngineeringUnits.energy(exhibit.die().price())));}
}
