package io.github.tki_sor.veilmatics.client.processscene;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class RailJunctionScreen extends BenchScreen {
    static final String ID="warehousing/rail_fluid_junction";
    private final RailJunctionExhibit compact=new RailJunctionExhibit(false),tall=new RailJunctionExhibit(true);
    private boolean high=true;
    RailJunctionScreen(Screen parent){super(parent,label("title"),-30,30,WATER);}
    private static Component label(String key){return Component.translatable("jei.veilmatics.rail_junction."+key);}
    @Override void controls(){
        int y=toolY();
        key(split+1,y,dock-3,19,()->label("one_berth"),()->high=false,()->!high);
        key(split+1,y+23,dock-3,19,()->label("two_berths"),()->high=true,()->high);
    }
    @Override double seconds(){return RailJunctionExhibit.CYCLE/(double)Electrical.TICKS_PER_SECOND;}
    @Override float fit(){return Math.min(frame.width()/(high?13.5f:7.5f),frame.height()/(high?9.4f:6.15f));}
    @Override BenchRenderer.Subject model(){
        var bench=high?tall:compact;float tick=(float)phase;
        return c->{bench.stand().submit(c);bench.drawPhase(c,tick);};
    }
    @Override void details(GuiGraphicsExtractor g,BenchProjection lens){
        var flow=RailJunctionExhibit.flow(high,(float)phase);int y=toolY()+63;
        pair(g,y,label("room"),EngineeringUnits.volume(RailJunctionExhibit.ROOM-flow.stored()),WATER);
        pair(g,y+13,label("delivered"),EngineeringUnits.volume(flow.stored()),GREEN);
        pair(g,y+26,label("onboard"),EngineeringUnits.volume(flow.waiting()),COPPER);
    }
}
