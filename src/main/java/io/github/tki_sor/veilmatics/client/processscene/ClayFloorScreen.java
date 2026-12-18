package io.github.tki_sor.veilmatics.client.processscene;

import io.github.tki_sor.veilmatics.server.ClayWorks;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class ClayFloorScreen extends BenchScreen {
    private static final String DIRT="clay_floor/clay_dirt",MUD="clay_floor/clay_mud";
    private final ClayFloorExhibit[][] examples=new ClayFloorExhibit[2][2];
    private boolean wet,wire;
    static boolean supports(String id){
        return DIRT.equals(id)||MUD.equals(id)||(DIRT+"_cut").equals(id)||(MUD+"_cut").equals(id);
    }
    ClayFloorScreen(Screen origin,String path){
        super(origin,label("scene"),-33,26,COPPER);
        wet=path.startsWith(MUD);wire=path.endsWith("_cut");
        for(int i=0;i<2;i++)for(int j=0;j<2;j++)examples[i][j]=new ClayFloorExhibit(i>0,j>0);
    }
    private static Component label(String k){return Component.translatable("jei.veilmatics.clay_floor."+k);}
    @Override void controls(){
        int left=split+1,half=(dock-4)/2;
        key(left,toolY(),half,19,()->label("dry_label"),()->wet=false,()->!wet);
        key(left+half+2,toolY(),half,19,()->label("mud_label"),()->wet=true,()->wet);
        key(left,toolY()+29,dock-3,19,()->label(wire?"cut_label":"block_label"),()->wire=!wire,()->wire);
    }
    @Override double seconds(){return ClayFloorExhibit.BATCH_TICKS/(double)Electrical.TICKS_PER_SECOND;}
    @Override float fit(){return Math.min(frame.width()/5.3f,frame.height()/4.1f);}
    @Override BenchRenderer.Subject model(){
        var scene=examples[wet?1:0][wire?1:0];float t=(float)phase;
        return c->{scene.stand().submit(c);scene.drawPhase(c,t);};
    }
    @Override void details(GuiGraphicsExtractor g,BenchProjection lens){
        int top=toolY()+69;
        pair(g,top,word("water"),EngineeringUnits.volume(wet?0:ClayWorks.WASH_MB),WATER);
        pair(g,top+13,label("shaft"),"1",COPPER);
        pair(g,top+26,label("output"),Integer.toString(wire?ClayWorks.PIECES:1),GREEN);
    }
}
