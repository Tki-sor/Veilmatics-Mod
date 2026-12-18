package io.github.tki_sor.veilmatics.client.processscene;

import io.github.tki_sor.veilmatics.server.ClayWorks;
import io.github.tki_sor.veilmatics.server.PaperMill;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class PaperFloorScreen extends BenchScreen {
    private final PaperFloorExhibit[][] exhibits=new PaperFloorExhibit[2][2];
    private boolean rolled,bamboo;
    static boolean supports(String path){return path.startsWith("clay_floor/paper_");}
    PaperFloorScreen(Screen parent,String path){super(parent,label("scene"),-34,25,COPPER);
        rolled=path.endsWith("_rolled");bamboo=path.contains("_bamboo");
        for(int i=0;i<2;i++)for(int j=0;j<2;j++)exhibits[i][j]=new PaperFloorExhibit(i!=0,j!=0);}
    static Component label(String key){return Component.translatable("jei.veilmatics.paper_floor."+key);}
    @Override void controls(){int x=split+1,half=(dock-4)/2;key(x,toolY(),half,19,()->label("cane"),()->bamboo=false,()->!bamboo);
        key(x+half+2,toolY(),half,19,()->label("bamboo"),()->bamboo=true,()->bamboo);
        key(x,toolY()+29,dock-3,19,()->label(rolled?"rolled":"sundried"),()->rolled=!rolled,()->rolled);}
    @Override double seconds(){return 3*ClayWorks.STEP/(double)Electrical.TICKS_PER_SECOND;}
    @Override float fit(){return Math.min(frame.width()/6.1f,frame.height()/4.95f);}
    @Override BenchRenderer.Subject model(){var e=exhibits[rolled?1:0][bamboo?1:0];float t=(float)phase;return c->{e.stand().submit(c);e.drawPhase(c,t);};}
    @Override void details(GuiGraphicsExtractor g,BenchProjection lens){int y=toolY()+69;
        pair(g,y,word("water"),EngineeringUnits.volume(PaperMill.WATER_MB),WATER);
        pair(g,y+13,label("work"),rolled?"2":"1",COPPER);pair(g,y+26,label("yield"),"1",GREEN);}
}
