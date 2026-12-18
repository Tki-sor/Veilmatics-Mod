package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT;

import io.github.tki_sor.veilmatics.server.DeepLodes;
import io.github.tki_sor.veilmatics.server.GangueScreen;
import io.github.tki_sor.veilmatics.simulation.MineCycle;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// Three real sampled districts. One drawing describes its own rock, not a
/// universal lottery. Mining the same four units without the attachment does
/// not make an independently claimable pile of fines.
final class FinesPlate extends ProcessPlate {
    static MachineRecipe district(String id,int x,int z){
        var ore=DeepLodes.at(49,x,z);
        var seam=GangueScreen.seam(49,ore);
        var primary=ore.material()==DeepLodes.Material.IRON?Items.RAW_IRON:Items.RAW_COPPER;
        int trips=seam.stride()/ore.grade();
        // With the two-guide-level electrical rig pictured here a lift costs
        // one basic haul. No throughput bonus, and no second motor, for the screen.
        return MachineRecipes.card(MachineRecipe.Machine.MINING,"fines_"+id,"fines."+id,List.of(),
                List.of(stack(BOTTOM,PIT_WINDER_ITEM.get(),1),stack(TOP,ORE_TIPPLER_ITEM.get(),1),
                        stack(LEFT,GANGUE_SCREEN_ITEM.get(),1),stack(REAR,GEOLOGIC_SAMPLER.get(),1)),
                List.of(stack(FRONT,primary,trips*ore.grade()),stack(LEFT,seam.material(),1)),
                new ProcessStats(ProcessStats.Power.GRID_IN,trips*MineCycle.ENERGY_J,trips*MineCycle.TICKS,0),
                say("local"),say("fit"),say("block"));
    }
    private static Component say(String k){return MachineRecipe.text("fines."+k);}
    FinesPlate(MachineRecipe r){super(r,null,new Track(52,112,89));}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long units){
        ProcessIndicators.retained(b,r.kept().get(0),10,75,say("rig"));
        ProcessIndicators.retained(b,r.kept().get(1),71,29,say("fit"));
        ProcessIndicators.retained(b,r.kept().get(2),71,54,say("fit"));
        ProcessIndicators.retained(b,r.kept().get(3),9,34,say("local"));
        ProcessIndicators.stack(b,OUTPUT,r.outputs().get(0),175,30,say("rig"));
        ProcessIndicators.stack(b,OUTPUT,r.outputs().get(1),175,66,say("local"));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,19,204,122,0xff13232a);
        g.fill(45,42,49,92,0xff36525a);g.fill(49,44,51,90,0xffad8059);
        g.fill(51,35,68,39,0xff9d7556);
        g.fill(90,36,167,38,0xff765e4c);g.fill(90,39,167,40,0xff3a4b52);
        g.fill(78,45,80,54,0xff71848b);g.fill(84,45,85,54,0xff465b65);
        g.fill(91,61,111,63,0xff708487);g.fill(109,63,114,70,0xff526d73);
        g.fill(112,70,166,72,0xff466469);
        g.fill(44,91,52,94,0xff554d45);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame frame){
        float phase=frame.phase();float lift=(phase*2)%1f;
        int bottom=86-(int)(47*Math.min(1f,lift/.64f));
        g.fill(55,36,56,bottom,0xff758b8f);g.fill(52,bottom,62,bottom+5,0xffac815b);
        g.fill(52,bottom+5,62,bottom+6,0xff3f5159);
        if(lift>.52f){
            int x=93+(int)(71*(lift-.52f)/.48f);
            g.fill(x,32,x+4,35,0xffa98a77);g.fill(x+1,31,x+3,33,0xffdfae83);
        }
        if(phase>.77f){float q=(phase-.77f)/.23f;
            int x=88+(int)(75*q),y=Math.min(69,52+(int)(q*45));
            int c=recipe.outputs().get(1).alternatives().getFirst()==Items.REDSTONE?0xffaf594a:0xffd6d0b5;
            g.fill(x,y-2,x+3,y+1,c);
        }
        text(g,say("assay"),24,23,42,SILVER);
        text(g,say("ore"),145,22,56,PAPER);text(g,say("grain"),145,57,67,MINT);
        text(g,rates().energy(),74,93,49,GOLD);text(g,rates().duration(),122,93,42,SILVER);
        ProcessIndicators.rail(g,52,112,89,phase,MINT);
    }
    @Override Component stage(double p){return say(p>.76?"grain":"ore");}
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){tip.add(say(y<51?"rig":x<95?"fit":"block"));}
}
