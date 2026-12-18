package io.github.tki_sor.veilmatics.client.jei;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.QuenchPreview;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.QuenchPlan;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.level.material.Fluids;
final class QuenchPlate extends ProcessPlate{
 static MachineRecipe recipe(boolean ring){return recipe(ring,false);}
 static MachineRecipe recipe(boolean ring,boolean track){
  var setup=QuenchPlan.exhibit(ring,track);var chamber=setup.floor();int length=Math.max(0,setup.route().size()-1);int energy=200*chamber.drop()*(ring?3:1)+400*length;
  return card(MachineRecipe.Machine.PRESS,track?"hot_transfer":ring?"hardened_race":"hardened_mandrel",track?"quench.rail":ring?"quench.race":"quench.shaft",
   List.of(stack(REAR,ring?FORGED_RING.get():STEPPED_SHAFT.get(),1)),(track?List.of(stack(TOP,QUENCH_HOOK_ITEM.get(),1),stack(REAR,QUENCH_RAIL_ITEM.get(),length),stack(FRONT,FORGE_PICKUP_ITEM.get(),1)):List.of(stack(TOP,QUENCH_HOOK_ITEM.get(),1))),List.of(stack(FRONT,ring?HARDENED_RACE.get():HARDENED_MANDREL.get(),1)),new ProcessStats(ProcessStats.Power.GRID_IN,energy,(ring?40:20)+5*((200*chamber.drop()*(ring?3:1)+499)/500)+10*length,0),
   List.of(new MachineRecipe.Liquid(INPUT,Fluids.WATER,ring?1000:250)),text("quench.hot"),text("quench.raise"));
 }
 static void slots(IRecipeLayoutBuilder b,MachineRecipe c,long bucket){
  ProcessIndicators.stack(b,INPUT,c.inputs().getFirst(),5,29);ProcessIndicators.stack(b,OUTPUT,c.outputs().getFirst(),180,43);ProcessIndicators.retained(b,c.kept().getFirst(),7,93,text("quench.raise"));
  if(c.kept().size()==3){ProcessIndicators.retained(b,c.kept().get(1),34,101,text("quench.track"));ProcessIndicators.retained(b,c.kept().get(2),54,101,text("quench.cold"));}
  var water=c.liquids().getFirst();b.addSlot(water.role(),7,51).setFluidRenderer(bucket,false,13,26).add(water.fluid(),bucket*water.millibuckets()/1000).addRichTooltipCallback(ProcessLayout.hint(text("quench.reclaim")));
 }
 static void paint(GuiGraphicsExtractor g,MachineRecipe c){g.fill(0,0,204,122,INK);g.fill(29,10,176,87,0xff152a34);g.fill(4,79,22,80,WATER);g.fill(180,63,197,64,MINT);}
 private final QuenchPreview preview;private final boolean ring,track;
 QuenchPlate(MachineRecipe c){super(c,null,new Track(35,89,131));ring=c.id().getPath().endsWith("/hardened_race");track=c.id().getPath().endsWith("/hot_transfer");preview=new QuenchPreview(ring,track);}
 @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){preview.panel(g,29,10,145,77,f.phase());ProcessIndicators.rail(g,35,89,131,f.phase(),WATER);
  ProcessArt.text(g,text("quench.spec",ring?1000:250,EngineeringUnits.energy(200*preview.bath().drop()*(ring?3:1)+preview.travelJ())),track?138:97,102,track?109:153,PAPER);}
 @Override void describeProcess(ITooltipBuilder t,double x,double y){t.add(text(ring?"quench.wide":"quench.narrow"));t.add(text(track?"quench.track":"quench.hot"));if(track)t.add(text("quench.cold"));}
}
