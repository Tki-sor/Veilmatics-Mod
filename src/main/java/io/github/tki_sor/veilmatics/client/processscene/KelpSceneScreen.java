package io.github.tki_sor.veilmatics.client.processscene;

import io.github.tki_sor.veilmatics.server.KelpFarm;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/// JEI's three-dimensional workbench uses exactly the same block-state
/// assembly as the technology tree. Neither view owns or ticks a world.
final class KelpSceneScreen extends BenchScreen {
    static final String OCEAN="forestry/kelp_ocean",INLAND="forestry/kelp_channel";
    private static final int STEPS=KelpFarm.GROWTH.getPossibleValues().getLast()-1;
    private final KelpExhibit coast=new KelpExhibit(false),channel=new KelpExhibit(true);
    private boolean inland,water=true;

    KelpSceneScreen(Screen parent,boolean inland){
        super(parent,label("scene"),-28,29,GREEN);
        this.inland=inland;
    }
    private static Component label(String key){return Component.translatable("jei.veilmatics.kelp_farm."+key);}
    @Override void controls(){
        int top=toolY(),w=dock-3;
        key(split+1,top,w,19,()->label("ocean"),()->inland=false,()->!inland);
        key(split+1,top+23,w,19,()->label("channel"),()->inland=true,()->inland);
        key(split+1,top+50,w,17,()->label(water?"water_shown":"water_hidden"),()->water=!water,()->water);
    }
    @Override double seconds(){return KelpFarm.CYCLE/(double)Electrical.TICKS_PER_SECOND;}
    @Override float fit(){return Math.min(frame.width()/7.4f,frame.height()/5.3f);}
    @Override BenchRenderer.Subject model(){
        var shown=inland?channel:coast;float t=(float)phase;boolean fluid=water;
        return c->{shown.stand().submit(c);shown.draw(c,t,fluid);};
    }
    @Override void details(GuiGraphicsExtractor g,BenchProjection lens){
        int top=toolY()+80;
        pair(g,top,word("water"),EngineeringUnits.volume(inland?STEPS*KelpFarm.WATER:0),WATER);
        int strokes=KelpFarm.HARVEST_STROKES+(inland?STEPS*KelpFarm.GROWTH_STROKES:0);
        pair(g,top+13,label("shaft"),Integer.toString(strokes),COPPER);
        pair(g,top+26,label("harvest"),Integer.toString(KelpFarm.YIELD),GREEN);
    }
}
