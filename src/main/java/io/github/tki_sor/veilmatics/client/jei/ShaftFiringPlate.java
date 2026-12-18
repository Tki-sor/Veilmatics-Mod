package io.github.tki_sor.veilmatics.client.jei;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.FiringTower;
import java.util.List;
import java.util.ArrayList;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// A regenerative kiln has no electric rating. The bill shows one whole
/// fuel item; the firing interval concerns one charge, not time spent waiting
/// for stone, a ready neighbour or a free draw arch.
final class ShaftFiringPlate extends ProcessPlate {
    static List<MachineRecipe> recipes(){
        var cards=new ArrayList<MachineRecipe>();
        for(var material:FiringTower.charges())for(boolean linked:new boolean[]{false,true}){
            int lot=FiringTower.chargeCapacity(1),runs=linked?3:2,count=lot*runs;
            var retained=new ArrayList<>(List.of(stack(Port.BOTTOM,CALCINING_FIREBOX.get(),1),stack(Port.LEFT,KILN_DRAW_ARCH.get(),linked?2:1),stack(Port.LEFT,FIRING_COURSE.get(),linked?2:1),stack(Port.TOP,KILN_CHARGE_BELL.get(),linked?2:1)));
            if(linked)retained.add(stack(Port.TOP,KILN_CROSSFLUE.get(),1));
            cards.add(new MachineRecipe(Machine.SHAFT_FIRING.recipeId(material.key()+(linked?"_linked":"")),text(linked?"shaft_firing.paired":"shaft_firing.single",new net.minecraft.world.item.ItemStack(material.out()).getHoverName()),
                List.of(stack(Port.TOP,material.raw(),count),new Stack(Port.LEFT,List.of(Items.COAL,Items.CHARCOAL),1)),retained,List.of(stack(Port.BOTTOM,material.out(),count)),
                List.of(text(linked?"shaft_firing.return":"shaft_firing.cold")),new ProcessStats(ProcessStats.Power.FUEL,1,runs*FiringTower.chargeTicks(1),0),List.of()));
        }
        // A packed biomass block is not interchangeable with one coal: it has its own real material bill.
        int fuel=FiringTower.KELP_BLOCK_UNITS;
        cards.add(new MachineRecipe(Machine.SHAFT_FIRING.recipeId("coastal_fuel"),text("shaft_firing.kelp_title"),
            List.of(stack(Port.TOP,Items.CLAY_BALL,fuel),stack(Port.LEFT,Items.DRIED_KELP_BLOCK,1)),
            List.of(stack(Port.BOTTOM,CALCINING_FIREBOX.get(),1),stack(Port.LEFT,KILN_DRAW_ARCH.get(),1),stack(Port.LEFT,FIRING_COURSE.get(),1),stack(Port.TOP,KILN_CHARGE_BELL.get(),1)),
            List.of(stack(Port.BOTTOM,Items.BRICK,fuel)),List.of(text("shaft_firing.kelp_bill",fuel)),
            new ProcessStats(ProcessStats.Power.FUEL,1,Math.ceilDiv(fuel,FiringTower.chargeCapacity(1))*FiringTower.chargeTicks(1),0),List.of()));
        return List.copyOf(cards);
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        ProcessIndicators.stack(b,INPUT,r.inputs().getFirst(),10,26,text("shaft_firing.raw"));ProcessIndicators.stack(b,INPUT,r.inputs().get(1),10,65,text("shaft_firing.fuel"));
        ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),177,66,text("shaft_firing.draw"));
        for(int i=0;i<r.kept().size();i++)ProcessIndicators.retained(b,r.kept().get(i),8+i*17,99,text("shaft_firing.parts"));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(31,73,68,77,0xff365057);g.fill(31,74,68,75,0xffb77a52);g.fill(140,83,180,86,0xff31454b);
    }
    private final boolean regenerative,kelpFuel;
    ShaftFiringPlate(MachineRecipe r){super(r,null,new Track(111,109,73));regenerative=r.id().getPath().endsWith("_linked");kelpFuel=r.id().getPath().endsWith("coastal_fuel");}
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        if(y<90&&x>40&&x<164)tip.add(kelpFuel?text("shaft_firing.kelp_bill",FiringTower.KELP_BLOCK_UNITS):text(regenerative?"shaft_firing.return":"shaft_firing.cold"));
    }
    private static void chamber(GuiGraphicsExtractor g,int x,int y,boolean live,float t){
        int brick=0xff976e54,iron=0xff354e55,lit=0xffd58c57;
        g.fill(x-2,y-3,x+31,y,iron);g.fill(x+5,y-6,x+24,y-2,0xff547177);
        g.fill(x,y,x+6,y+38,brick);g.fill(x+23,y,x+29,y+38,brick);
        for(int i=0;i<4;i++){int yy=y+4+8*i;g.fill(x-2,yy,x+7,yy+2,iron);g.fill(x+22,yy,x+31,yy+2,iron);}
        int fill=live?Math.clamp((int)(32*Math.min(1,t*4)),1,32):9;
        g.fill(x+7,y+33-fill,x+22,y+33,live?0xffa15e42:0xff617478);
        if(live){g.fill(x+7,y+29,x+22,y+32,lit);if(t>.72){int down=(int)(18*(t-.72)/.28);g.fill(x+12,y+34+down,x+18,y+37+down,brick);}}
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        float t=f.phase();boolean second=regenerative&&t>.5f;int a=62,b=121;chamber(g,a,37,!second,(t*2)%1);
        if(regenerative){chamber(g,b,31,second,(t*2)%1);g.fill(a+27,26,b+3,30,0xff344c53);g.fill(a+24,26,a+29,36,0xff344c53);
            int q=(int)(31*((t*2)%1));int x=second?b-q:a+28+q;g.fill(x,27,x+4,29,0xffd09b6c);}
        ProcessArt.text(g,text("shaft_firing.time",Component.literal(io.github.tki_sor.veilmatics.simulation.EngineeringUnits.duration(FiringTower.chargeTicks(1)/20.0))),145,95,95,SILVER);
        ProcessIndicators.rail(g,111,109,73,t,MINT);
    }
}
