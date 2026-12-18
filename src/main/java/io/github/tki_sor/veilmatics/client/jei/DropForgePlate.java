package io.github.tki_sor.veilmatics.client.jei;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.DropForgePreview;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.ForgePlan;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
final class DropForgePlate extends ProcessPlate{
    static MachineRecipe recipe(boolean broad){
        var f=ForgePlan.exhibit(broad).frame();int n=broad?2:1;
        // One page is a single representative forging, not a fictitious time promise for every large frame.
        int ticks=5*((f.blow()+499)/500-1)+4+f.lift()+5;
        return card(MachineRecipe.Machine.PRESS,broad?"forged_ring":"stepped_shaft",broad?"forging.ring":"forging.shaft",
            List.of(stack(REAR,broad?ROLLED_STEEL_SLEEVE.get():IRON_BLANK.get(),broad?1:2),stack(TOP,STEEL_PLATE.get(),n)),
            List.of(stack(BOTTOM,FORGE_HOIST_ITEM.get(),1)),
            List.of(stack(FRONT,broad?FORGED_RING.get():STEPPED_SHAFT.get(),1)),new ProcessStats(ProcessStats.Power.GRID_IN,f.blow(),ticks,0),
            text("forging.load"),text("forging.heat"),text("forging.weight"));
    }
    static MachineRecipe reeved(){
        var rig=ForgePlan.rigged();var f=rig.view().frame();int stroke=rig.pull()*200;
        int ticks=5*(Math.ceilDiv(f.blow(),stroke)-1)+4+f.lift()+5;
        return card(MachineRecipe.Machine.PRESS,"reeved_ring","forging.reeved",List.of(stack(REAR,ROLLED_STEEL_SLEEVE.get(),1),stack(TOP,STEEL_PLATE.get(),2)),
            List.of(stack(BOTTOM,FORGE_ROPE_DRUM_ITEM.get(),1),stack(BOTTOM,FORGE_RUNNING_BLOCK_ITEM.get(),2)),List.of(stack(FRONT,FORGED_RING.get(),1)),
            new ProcessStats(ProcessStats.Power.PRESS,f.blow(),ticks,0),text("forging.compare"),text("forging.heat"));
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe c,long unused){
        ProcessIndicators.stack(b,INPUT,c.inputs().get(0),6,25);ProcessIndicators.stack(b,INPUT,c.inputs().get(1),6,46);
        ProcessIndicators.stack(b,OUTPUT,c.outputs().getFirst(),180,43);
        ProcessIndicators.retained(b,c.kept().getFirst(),7,93,text("forging.weight"));
        if(c.kept().size()>1)ProcessIndicators.stack(b,CRAFTING_STATION,c.kept().get(1),180,68,text("forging.compare")).setSlotName("rig_blocks");
        b.addSlot(INPUT,7,67).addItemStack(Items.CHARCOAL.getDefaultInstance()).addItemStack(Items.COAL.getDefaultInstance())
            .addRichTooltipCallback((view,tip)->tip.add(text("forging.heat")));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe c){g.fill(0,0,204,122,INK);g.fill(29,10,176,87,0xff192e36);g.fill(3,86,24,87,GOLD);g.fill(179,62,200,63,MINT);}
    private DropForgePreview exhibit;private final boolean reeved;
    private final ForgePlan.Roped[] plans=new ForgePlan.Roped[3];
    private final DropForgePreview[] samples=new DropForgePreview[3];
    private int current=-1,displayed=-1;
    DropForgePlate(MachineRecipe c){super(c,null,new Track(35,89,131));reeved=c.id().getPath().endsWith("/reeved_ring");
        if(!reeved)exhibit=new DropForgePreview(c.id().getPath().endsWith("/forged_ring"));else sync();}
    private int count(){return preview().setting(0,2);}
    private ForgePlan.Roped plan(int n){if(plans[n]==null)plans[n]=ForgePlan.rigged(n);return plans[n];}
    private int pulls(ForgePlan.Roped r){return Math.ceilDiv(r.view().frame().blow(),r.pull()*200);}
    private int interval(ForgePlan.Roped r){return 5*(pulls(r)-1)+4+Math.min(8,r.view().frame().lift())+5;}
    private void sync(){
        int n=count();if(current==n)return;var r=plan(n);
        if(samples[n]==null)samples[n]=new DropForgePreview(true,r);exhibit=samples[n];current=n;
        preview().cycleTicks(interval(r),now());
    }
    @Override int keyAt(double x,double y){return reeved&&x>=32&&x<128&&y>=95&&y<107?(int)(x-32)/32:-1;}
    @Override void pressKey(int k){if(k>=0&&k<3){preview().settingAt(0,k);sync();}}
    @Override boolean adjustable(IRecipeSlotDrawable s){return "rig_blocks".equals(s.getSlotName().orElse(""));}
    @Override boolean visible(IRecipeSlotDrawable s){return count()>0;}
    @Override void displayOrder(IRecipeSlotDrawable s){int n=count();if(displayed!=n){s.clearDisplayOverrides();s.createDisplayOverrides().add(new ItemStack(FORGE_RUNNING_BLOCK_ITEM.get(),n));displayed=n;}}
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        if(reeved)sync();var d=exhibit.forge();exhibit.panel(g,29,10,145,77,f.phase());ProcessIndicators.rail(g,35,89,131,f.phase(),MINT);
        if(reeved){
            for(int i=0;i<3;i++){
                int x=32+i*32;boolean selected=i==current;
                g.fill(x,95,x+30,107,selected?0xff24444b:overKey(i)?0xff223a40:0xff182a32);
                if(selected)g.fill(x+1,105,x+29,106,MINT);
                ProcessArt.text(g,Component.literal(plan(i).falls()+"∶1"),x+15,96,27,selected?MINT:PAPER);
            }
            var r=plan(current);
            ProcessArt.text(g,text("forging.pulls",EngineeringUnits.energy(r.pull()*200),pulls(r)),90,111,115,PAPER);
            ProcessArt.text(g,Component.literal(EngineeringUnits.energy(d.blow())),167,99,56,GOLD);
        }else{
            ProcessArt.text(g,text("forging.stroke",d.weights().size(),d.lift()),85,103,115,PAPER);
            ProcessArt.text(g,Component.literal(EngineeringUnits.energy(d.blow())),168,103,60,GOLD);
        }
    }
    @Override void describeProcess(ITooltipBuilder t,double x,double y){
        if(reeved){
            int key=keyAt(x,y);var r=plan(key<0?count():key);
            t.add(text("forging.compare"));t.add(text("forging.pulls",EngineeringUnits.energy(r.pull()*200),pulls(r)));
            t.add(text("forging.shaft_only",EngineeringUnits.energy(r.view().frame().blow())));
        }else{t.add(text("forging.heat"));t.add(text("forging.drive",EngineeringUnits.energy(exhibit.forge().blow())));}
    }
}
