package io.github.tki_sor.veilmatics.client;

import com.mojang.datafixers.util.Either;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.SeismicSection;
import io.github.tki_sor.veilmatics.server.ThermalSection;
import java.util.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;

/// A surveying sheet belongs to the field party: its only input is the record on
/// the paper. This plot neither reads the world's geology nor follows the player.
@EventBusSubscriber(value=Dist.CLIENT,modid=Veilmatics.MOD_ID)
public final class SeismicChartInk {
    private record Plot(SeismicSection.Record survey) implements TooltipComponent {}
    @SubscribeEvent public static void register(RegisterClientTooltipComponentFactoriesEvent event){
        event.register(Plot.class,p->new Strip(p.survey));
    }
    @SubscribeEvent public static void gather(RenderTooltipEvent.GatherComponents event){
        var record=SeismicSection.read(event.getItemStack());if(record==null)return;
        var lines=event.getTooltipElements();lines.add(Math.min(1,lines.size()),Either.right(new Plot(record)));
    }
    private record Strip(SeismicSection.Record record) implements ClientTooltipComponent {
        static final int PITCH=5, HEAVY=0xffddbb85, IRON=0xffbacad0, COPPER=0xffe2a06d, QUIET=0xff62747a;
        static final int FIELD=0xff14242a, RULE=0xff375057, ORIGIN=0xff94dcce;
        static Component caption(String id){return Component.translatable("seismic.veilmatics."+id);}
        @Override public int getHeight(Font f){return 51+record.thermal().stream().map(ThermalSection.Mark::dir).distinct().toList().size()*24;}
        @Override public int getWidth(Font f){
            return Math.max(record.thermal().isEmpty()?0:104,59+Math.max(f.width(caption("legend_wide")),Math.max(f.width(caption("legend_narrow")),f.width(caption("legend_origin")))));
        }
        @Override public void extractImage(Font font,int x,int y,int width,int height,GuiGraphicsExtractor g){
            int left=x+1,top=y+2,cx=left+22,cz=top+22;
            g.fill(left,top,left+45,top+45,FIELD);
            for(int i=-4;i<=4;i++)for(int j=-4;j<=4;j++){
                int xx=cx+i*PITCH,zz=cz+j*PITCH;g.fill(xx,zz,xx+1,zz+1,RULE);
            }
            // Paint broad returns first. Only a resolved cell gets a filled
            // center; the three possible cells in a wide response stay open.
            for(int pass=0;pass<2;pass++)for(var echo:record.echoes()){
                if(echo.narrow()!=(pass==1))continue;
                int dx=record.cx(echo)-record.originX(),dz=record.cz(echo)-record.originZ();
                int nx=Integer.signum(dz),nz=-Integer.signum(dx);
                int ink=switch(echo.mask()){case 1->IRON;case 2->COPPER;case 3->HEAVY;default->QUIET;};
                for(int q=echo.narrow()?0:-1;q<=(echo.narrow()?0:1);q++){
                    int xx=cx+(dx+nx*q)*PITCH,zz=cz+(dz+nz*q)*PITCH;
                    if(echo.mask()==0){g.fill(xx-1,zz,xx+2,zz+1,QUIET);continue;}
                    if(echo.narrow()){g.fill(xx-1,zz-1,xx+2,zz+2,ink);}
                    else{g.fill(xx-1,zz-1,xx+1,zz,ink);g.fill(xx+1,zz,xx+2,zz+2,ink);}
                }
            }
            g.fill(cx-1,cz-1,cx+2,cz+2,ORIGIN);g.fill(cx,cz-3,cx+1,cz-1,ORIGIN);
            int tx=left+50;
            g.fill(tx,top+7,tx+3,top+10,ORIGIN);
            g.text(font,caption("legend_origin"),tx+6,top+4,0xffaec5c4,false);
            g.fill(tx,top+22,tx+3,top+25,HEAVY);
            g.text(font,caption("legend_narrow"),tx+6,top+19,0xffc9bda7,false);
            g.fill(tx,top+37,tx+2,top+38,HEAVY);g.fill(tx+2,top+38,tx+3,top+40,HEAVY);
            g.text(font,caption("legend_wide"),tx+6,top+34,0xffc9bda7,false);
            // Each row is a vertical cut along one actually calibrated bearing.
            // A large interval is hatched, not presented as an invented exact layer.
            int rowY=top+48;
            var directions=new LinkedHashMap<Integer,List<ThermalSection.Mark>>();
            for(var m:record.thermal())directions.computeIfAbsent(m.dir(),k->new ArrayList<>()).add(m);
            for(var row:directions.values()){
                g.fill(left,rowY,left+103,rowY+20,FIELD);
                g.text(font,row.getFirst().direction(),left+3,rowY+5,0xffb0c1c5,false);
                int ax=left+36,prevX=-1,prevY=0;
                g.fill(ax,rowY+10,ax+65,rowY+11,RULE);
                for(var m:row){
                    int px=ax+2+(m.band()-1)*21;
                    int y0=rowY+2+(39-m.high())*14/87,y1=rowY+3+(39-m.low())*14/87;
                    int ink=m.q0()==3?0xffe3a873:m.q0()==2?0xffbfa581:0xff879c9c;
                    if(m.narrow()){
                        g.fill(px,y0,px+15,y1+1,ink);
                        int mid=(y0+y1)/2;
                        if(prevX>=0){g.fill(prevX,Math.min(prevY,mid),prevX+1,Math.max(prevY,mid)+1,RULE);g.fill(prevX,mid,px,mid+1,RULE);}
                        prevX=px+15;prevY=mid;
                    }else{
                        g.fill(px,y0,px+15,y0+1,ink);g.fill(px,y1,px+15,y1+1,ink);
                        for(int xx=px+1;xx<px+15;xx+=4)g.fill(xx,y0,xx+1,y1+1,RULE);
                        prevX=-1;
                    }
                }
                rowY+=24;
            }
        }
    }
    private SeismicChartInk(){}
}
