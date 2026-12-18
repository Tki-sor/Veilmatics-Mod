package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.processscene.RailJunctionExhibit;
import io.github.tki_sor.veilmatics.simulation.RailBill;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// The cabinet is not another tank: show real remaining room, never twice
/// the displayed capacity when the player fits another platform.
final class RailJunctionPlate extends ProcessPlate {
    private static final String K="rail_junction.";
    static MachineRecipe recipe(){
        return card(MachineRecipe.Machine.WAREHOUSING,"rail_fluid_junction",K+"title",List.of(),
                List.of(stack(REAR,RAIL_FLUID_HEADER_ITEM.get(),1),stack(TOP,RAIL_FLUID_RISER_ITEM.get(),10),
                        stack(FRONT,RAIL_FLUID_COUPLER_ITEM.get(),2),stack(LEFT,SHUTTLE_DOCK_ITEM.get(),2),
                        stack(BOTTOM,RAIL_TANK_CART_ITEM.get(),2),stack(BOTTOM,Items.RAIL,6),
                        stack(RIGHT,VESSEL_PORT_ITEM.get(),1)),List.of(),
                new ProcessStats(ProcessStats.Power.GRID_IN,RailBill.JOULES,RailBill.PERIOD,0),
                text(K+"shared"),text(K+"slot_power",EngineeringUnits.energy(RailBill.JOULES)));
    }
    RailJunctionPlate(MachineRecipe r){super(r,null,new Track(47,87,117));}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        var labels=new String[]{"header","path","arm","platform","cart","track","vessel"};
        for(int i=0;i<labels.length;i++)
            ProcessIndicators.retained(b,r.kept().get(i),8+25*i,100,text(K+labels[i]));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(2,19,202,84,0xff172d37);
        g.fill(39,48,83,77,0xff466575);g.fill(46,53,76,73,0xff233943);
        g.fill(83,64,146,68,0xff8b6c53);g.fill(120,41,124,65,0xff738787);
        g.fill(121,40,154,43,0xff8b6c53);g.fill(143,58,152,73,0xff54747d);
        g.fill(150,63,190,67,0xff485d65);g.fill(153,40,190,44,0xff485d65);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        var flow=RailJunctionExhibit.flow(true,f.phase());
        int h=(flow.stored()*14)/RailJunctionExhibit.ROOM;
        if(h>0)g.fill(46,73-h,75,73,0xff538987);
        g.fill(158,58,167,63,0xff768c91);
        g.fill(158,35,167,40,flow.waiting()>0?0xffbe966f:0xff768c91);
        ProcessArt.text(g,text(K+"room"),54,24,81,SILVER);
        ProcessArt.text(g,Component.literal(EngineeringUnits.volume(RailJunctionExhibit.ROOM-flow.stored())),55,34,71,MINT);
        ProcessArt.text(g,text(K+"shared"),144,24,105,SILVER);
        ProcessIndicators.rail(g,47,87,117,f.phase(),MINT);
    }
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        if(x<84)tip.add(text(K+"vessel"));
        else if(x<151)tip.add(text(K+"path"));
        else tip.add(text(K+"platform"));
        tip.add(text(K+"slot_power",EngineeringUnits.energy(RailBill.JOULES)));
    }
}
