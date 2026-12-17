package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;

/// A cut through one melting bay. Toggle the second, vertically offset cell
/// to see what adding a physical crucible and winding does to supply demand.
/// The ingredient slots are always the bill for *one* heat.
final class VolumeMeltPlate extends ProcessPlate {
    private static final int MASONRY=0xff6d6964, IRON=0xff3b5157, BRONZE=0xffad7450;
    private final HotBlast.Load bill;
    private final boolean warm;
    private final int displayLots;
    private static boolean warm(MachineRecipe r){return r.id().getPath().startsWith("blast/volume_warm_");}
    private static HotBlast.Load fullPreheat(HotBlast.Load b){
        return new HotBlast.Load(b.column(),b.stoves(),b.material(),b.coils(),b.heat());
    }
    // The smallest closed fuel cycle: show real whole fuel items on the page
    // without saying that a single heat consumes an entire charcoal.
    private static int lots(HotBlast.Load b){
        int stock=b.column().castsPerFuel(),a=stock,c=b.heat();
        while(c!=0){int t=a%c;a=c;c=t;}return stock/a;
    }
    private final Component[][] numbers = new Component[2][3];

    static List<MachineRecipe> recipes(){
        return List.of(recipe("iron",HotBlast.IRON,Items.RAW_IRON,Items.IRON_INGOT),
                recipe("copper",HotBlast.COPPER,Items.RAW_COPPER,Items.COPPER_INGOT),
                recipe("crushed_iron",HotBlast.IRON|HotBlast.CRUSHED,CRUSHED_IRON.get(),Items.IRON_INGOT),
                recipe("crushed_copper",HotBlast.COPPER|HotBlast.CRUSHED,CRUSHED_COPPER.get(),Items.COPPER_INGOT),
                recipe("steel",HotBlast.STEEL,IRON_PLATE.get(),STEEL_PLATE.get()),
                recipe("warm_iron",HotBlast.IRON,Items.RAW_IRON,Items.IRON_INGOT),
                recipe("warm_copper",HotBlast.COPPER,Items.RAW_COPPER,Items.COPPER_INGOT),
                recipe("warm_crushed_iron",HotBlast.IRON|HotBlast.CRUSHED,CRUSHED_IRON.get(),Items.IRON_INGOT),
                recipe("warm_crushed_copper",HotBlast.COPPER|HotBlast.CRUSHED,CRUSHED_COPPER.get(),Items.COPPER_INGOT));
    }
    private static MachineRecipe recipe(String id,int material,ItemLike in,ItemLike out){
        var pure=HotBlast.inductionHeat(material);boolean warm=id.startsWith("warm_");
        var load=warm?fullPreheat(pure):pure;int n=warm?lots(load):1;
        var inputs=new ArrayList<Stack>();inputs.add(stack(Port.REAR,in,n*load.size()));
        if(load.coal(0)>0)inputs.add(new Stack(Port.TOP,List.of(Items.COAL,Items.CHARCOAL),load.coal(0)));
        if(warm)inputs.add(new Stack(Port.TOP,List.of(Items.COAL,Items.CHARCOAL),n*load.heat()/load.column().castsPerFuel()));
        var machinery=new ArrayList<>(List.of(stack(Port.BOTTOM,INDUCTION_HEARTH.get(),1),stack(Port.LEFT,MELT_CRUCIBLE.get(),1),
                        stack(Port.LEFT,HEARTH_WINDING.get(),1),stack(Port.REAR,CHARGE_HATCH.get(),1),
                        stack(Port.FRONT,CASTING_TAP.get(),1)));
        if(warm)machinery.add(stack(Port.TOP,CHARGE_REGENERATOR_ITEM.get(),1));
        return MachineRecipes.card(Machine.BLAST,"volume_"+id,"volume_melt."+id,inputs,machinery,
                List.of(stack(Port.FRONT,out,n*load.output())),
                new ProcessStats(ProcessStats.Power.GRID_IN,n*load.workJ(),n*load.ticks(),0),
                List.of(MachineRecipes.waterInput(n*load.waterMb())),warm?text("volume_melt.heated_lot",n):text("volume_melt.coupling"));
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        var lot=warm(r)?text("volume_melt.heated_lot",lots(HotBlast.inductionHeat(HotBlast.COPPER))):text("volume_melt.lot");
        ProcessIndicators.stack(b,INPUT,r.inputs().getFirst(),8,29,lot);
        if(r.inputs().size()>1)ProcessIndicators.stack(b,INPUT,r.inputs().get(1),8,50,text(warm(r)?"volume_melt.heat_charge":"volume_melt.carbon"));
        ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),179,40,lot);
        ProcessLayout.liquid(b,r.liquids().getFirst(),bucket,"volume_coolant",35,62,9,18)
                .addRichTooltipCallback(ProcessLayout.hint(text("volume_melt.coolant")));
        for(int i=0;i<r.kept().size();i++)
            ProcessIndicators.retained(b,r.kept().get(i),8+(warm(r)?17:21)*i,97,text(warm(r)&&i==r.kept().size()-1?"volume_melt.heat_charge":"volume_melt.coupling"));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        // Separate ore chute, induction bus, and water jacket. Visible gaps
        // are deliberate: they are not unused parts of a mandatory box.
        g.fill(26,35,54,38,IRON);g.fill(48,37,52,42,IRON);
        g.fill(39,58,42,62,WATER);g.fill(40,56,60,59,WATER);
        g.fill(37,79,41,84,WATER);g.fill(41,81,77,84,WATER);
        g.fill(92,48,168,51,IRON);g.fill(166,46,175,53,BRONZE);
        g.fill(97,87,196,88,0xff304852);
    }
    VolumeMeltPlate(MachineRecipe r){super(r,null,new Track(113,110,77));
        String id=r.id().getPath();
        int mat=id.endsWith("steel")?HotBlast.STEEL:id.endsWith("copper")?HotBlast.COPPER:HotBlast.IRON;
        var pure=HotBlast.inductionHeat(id.contains("crushed_")?mat|HotBlast.CRUSHED:mat);
        warm=warm(r);bill=warm?fullPreheat(pure):pure;displayLots=warm?lots(bill):1;
        for(int i=0;i<2;i++){
            int n=i+1;
            numbers[i][0]=Component.literal(EngineeringUnits.power(n*bill.watts()));
            numbers[i][1]=Component.literal(EngineeringUnits.volume(n*displayLots*bill.waterMb()));
            numbers[i][2]=Component.literal(EngineeringUnits.perMinute(n*bill.perMinute()));
        }
    }
    @Override int keyAt(double x,double y){return ProcessIndicators.inside(x,y,111,60,41,25)?0:-1;}
    private boolean dual(){return preview().setting(0,0)==1;}
    @Override void pressKey(int key){if(key==0)preview().settingAt(0,dual()?0:1);}
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        if(keyAt(x,y)==0){tip.add(text(dual()?"volume_melt.one":"volume_melt.two"));tip.add(text("volume_melt.coupling"));}
        else if(y>83&&x>97){tip.add(text("volume_melt.supply",numbers[dual()?1:0][0],numbers[dual()?1:0][1]));}
        else if(x>50&&x<161&&y<82)tip.add(warm?text("volume_melt.heated_lot",displayLots):text("volume_melt.lot"));
    }
    private static void bath(GuiGraphicsExtractor g,int x,int y,float phase,int metal,boolean live){
        g.fill(x,y,x+37,y+18,INK);
        g.fill(x+1,y+1,x+5,y+15,MASONRY);g.fill(x+31,y+1,x+36,y+15,MASONRY);
        g.fill(x+4,y+12,x+33,y+16,MASONRY);
        g.fill(x+5,y+15,x+32,y+18,IRON);
        for(int i=0;i<3;i++){g.fill(x-2,y+4*i+2,x+4,y+4*i+4,BRONZE);g.fill(x+33,y+4*i+2,x+39,y+4*i+4,BRONZE);}
        if(!live)return;
        int fill=(int)(Math.min(1,phase*3)*Math.min(1,(1-phase)*7)*7);
        if(fill>0){g.fill(x+5,y+12-fill,x+31,y+12,metal);g.fill(x+5,y+12-fill,x+31,y+13-fill,0xffffd89c);}
        if(phase<.23){int b=(int)(22*phase/.23);g.fill(x+5+b/4,y-9+b/2,x+8+b/4,y-6+b/2,0xffb8a594);}
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        boolean both=dual();int i=both?1:0;
        int metal=(bill.material()&HotBlast.METAL)==HotBlast.COPPER?0xffd88953:0xffd39b60;
        float pass=warm?(f.phase()*displayLots)%1:f.phase();
        bath(g,59,40,pass,metal,true);
        if(warm){
            // Cross section of the working brick checker beside the bath.
            g.fill(50,43,57,57,IRON);g.fill(51,44,56,56,BRONZE);
            for(int y=45;y<55;y+=3)g.fill(52,y,55,y+1,0xffed9b64);
        }
        if(both){g.fill(94,53,104,55,IRON);g.fill(101,53,104,71,IRON);g.fill(104,69,112,71,IRON);}
        bath(g,113,62,pass,metal,both);
        if(!both||overKey(0)){int c=overKey(0)?PAPER:SILVER;g.fill(129,70,136,71,c);if(!both)g.fill(132,67,133,74,c);}
        if(pass>.78){int x=96+(int)((pass-.78)/.22*76);g.fill(x,45,x+6,48,metal);}
        ProcessArt.text(g,rates().duration(),133,35,59,PAPER);
        ProcessArt.text(g,numbers[i][2],174,66,52,MINT);
        ProcessArt.text(g,numbers[i][1],45,85,51,WATER);
        ProcessArt.text(g,numbers[i][0],143,95,77,GOLD);
        ProcessIndicators.rail(g,113,110,77,f.phase(),MINT);
    }
}
