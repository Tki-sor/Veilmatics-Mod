package io.github.tki_sor.veilmatics.client;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.*;
import io.github.tki_sor.veilmatics.server.ReheatPlan;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.util.LightCoordsUtil;
public final class ReheatPreview{
    private final ReheatPlan.View plant,alternate;private final BenchStand stand;
    private BenchRenderer.Models baked=new BenchRenderer.Models();
    public ReheatPreview(boolean wide){this(wide,false);}
    public ReheatPreview(boolean wide,boolean tiered){this(wide,tiered,false);}
    public ReheatPreview(boolean wide,boolean tiered,boolean sorted){
        plant=sorted?ReheatPlan.sorted(false):ReheatPlan.show(wide,tiered);alternate=sorted?ReheatPlan.sorted(true):null;
        stand=new BenchStand(sorted?7:tiered?6:5,4,-.5);
    }
    public ReheatPlan.View furnace(){return plant;}
    ResearchScene.Layout layout(){return new ResearchScene.Layout(146,24,alternate!=null?7.55f:plant.tiered()?6.45f:5.45f,plant.tiered()?3.65f:2.17f,4.55f);}
    BenchStand stand(){return stand;}
    public void panel(GuiGraphicsExtractor g,int x,int y,int w,int h,float phase){
        var area=new ScreenRectangle(x,y,w,h).transformAxisAligned(g.pose());var l=layout();float size=l.fit(area.width(),area.height(),146,24);
        g.submitPictureInPictureRenderState(new BenchRenderer.View(area,146,24,size,c->{stand.submit(c);draw(c,phase*160);}));
    }
    void draw(BenchRenderer.Canvas canvas,float tick){
        if(!baked.current())baked=new BenchRenderer.Models();var c=baked.on(canvas);
        int xc=2,zc=1;plant.skin().forEach((p,v)->c.block(v,-p.getX()+xc,p.getY(),-p.getZ()+zc,1));
        var shown=alternate!=null&&!WorkshopMotion.reduced()&&(Math.floorDiv((long)tick,160)&1)==1?alternate:plant;
        int cut=shown.soak(),limit=shown.firing(),last=shown.way().size()-1;double phase=WorkshopMotion.reduced()?.55:Math.floorMod((long)tick,160)/160.;
        double time=phase*(last+limit+2);int step=Math.min(last,(int)time),heat=0;
        if(time>=cut){heat=Math.min(limit,(int)(time-cut));step=Math.min(last,cut+(int)Math.max(0,time-cut-limit));}
        var at=shown.way().get(step);var prev=step>0&&!(time>=cut&&time<cut+limit)?shown.way().get(step-1):at;
        var st=new HydroKinetics.State();st.reheating=st.show=true;st.gear=10;st.heatClock=32;st.gearTurns=WorkshopMotion.reduced()?-1:0;
        long a=at.asLong(),b=prev.asLong();st.gearWheels=new int[]{shown.broad()?2:1,(int)(a>>>32),(int)a,heat,0,320,(int)(b>>>32),(int)b,step,32-(int)(9*(time-Math.floor(time)))};
        st.lightCoords=LightCoordsUtil.FULL_BRIGHT;var e=ResearchScene.observer(c).pos;st.eye=new SolidView(16*(e.x-.5+xc),16*(e.y-.5),16*(e.z-.5+zc));
        var m=c.pose();m.pushPose();m.rotateDegrees(Axis.YP,180);m.translate(-.5f-xc,-.5f,-.5f-zc);HydroKinetics.draw(st,m,c.out());m.popPose();
    }
}
