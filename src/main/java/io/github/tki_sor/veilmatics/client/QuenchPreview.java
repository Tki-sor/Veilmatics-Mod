package io.github.tki_sor.veilmatics.client;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.*;
import io.github.tki_sor.veilmatics.server.QuenchPlan;
import io.github.tki_sor.veilmatics.server.QuenchFloor;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.util.LightCoordsUtil;

/// The bay and working lift are made from the same playable quench sections.
public final class QuenchPreview {
    private final QuenchPlan.View machine;
    private final BenchStand stand;private final boolean broad,railway;
    private BenchRenderer.Models baked=new BenchRenderer.Models();
    public QuenchPreview(boolean broad){this(broad,false);}
    public QuenchPreview(boolean broad,boolean railway){this.broad=broad;this.railway=railway;machine=QuenchPlan.exhibit(broad,railway);int s=broad?5:3;stand=new BenchStand(railway?5:broad?4:3,railway?6:broad?5:4,-.5);}
    public QuenchFloor.Layout bath(){return machine.floor();}
    public int travelJ(){return 400*Math.max(0,machine.route().size()-1);}
    ResearchScene.Layout layout(){if(railway)return new ResearchScene.Layout(138,28,5,3.25f,6.2f,.06f);int s=broad?5:3;return new ResearchScene.Layout(142,31,broad?4.5f:3.3f,broad?3.35f:2.2f,broad?4.7f:3.65f);}
    BenchStand stand(){return stand;}
    public void panel(GuiGraphicsExtractor g,int x,int y,int w,int h,float phase){
        var area=new ScreenRectangle(x,y,w,h).transformAxisAligned(g.pose());var l=layout();float size=l.fit(area.width(),area.height(),142,23);
        g.submitPictureInPictureRenderState(new BenchRenderer.View(area,142,23,size,c->{stand.submit(c);draw(c,phase*40);}));
    }
    void draw(BenchRenderer.Canvas canvas,float tick){
        if(!baked.current())baked=new BenchRenderer.Models();var c=baked.on(canvas);
        machine.skin().forEach((p,s)->c.block(s,-p.getX(),p.getY(),-p.getZ(),1));
        var h=bath().hook();var s=new HydroKinetics.State();s.quenching=s.show=true;s.gearWheels=machine.geometry();
        double phase=Math.floorMod((long)tick,80)/80.;s.plateGauge=(broad?2:1)*(phase<.56?1:-1);s.plateFlow=WorkshopMotion.reduced()?.2:phase<.2?1-phase/.2:phase<.56?0:Math.min(1,(phase-.56)/.34);s.plateSheets=phase<.56?8:5;
        if(railway){double t=WorkshopMotion.reduced()?.46:Math.floorMod((long)tick,160)/160.;
            var route=machine.route();int n=route.size()-1;double along=t<.29?t/.29:t<.39?1:t<.68?1-(t-.39)/.29:0;
            double idx=Math.clamp(along*n,0,n);int left=(int)Math.floor(idx);var a=route.get(left);var b=route.get(Math.min(left+1,n));
            float m=(float)(idx-left);s.hotCarriage=true;s.carriageX=16*(a.getX()+m*(b.getX()-a.getX()));s.carriageZ=16*(a.getZ()+m*(b.getZ()-a.getZ()));
            s.carriageStock=t>=.34&&t<.68?1:0;s.plateGauge=t>=.68&&t<.97?(t<.8?1:-1):0;s.plateFlow=t<.68?1:t<.75?1-(t-.68)/.07:t<.83?0:Math.min(1,(t-.83)/.1);
        }
        s.gear=32;s.lightCoords=LightCoordsUtil.FULL_BRIGHT;var e=ResearchScene.observer(c).pos;
        s.eye=new SolidView(16*(e.x-.5),16*(e.y-.5-h.getY()),16*(e.z-.5));
        var p=c.pose();p.pushPose();p.rotateDegrees(Axis.YP,180);p.translate(-.5f,h.getY()-.5f,-.5f);HydroKinetics.draw(s,p,c.out());p.popPose();
    }
}
