package io.github.tki_sor.veilmatics.client;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.*;
import io.github.tki_sor.veilmatics.server.ForgePlan;
import io.github.tki_sor.veilmatics.server.ForgeFrame;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.util.LightCoordsUtil;

/// Every support, die and hanging weight comes from a formed, buildable forging bay.
public final class DropForgePreview {
    private final ForgePlan.View machine;
    private final BenchStand stand;private final boolean broad;
    private BenchRenderer.Models baked=new BenchRenderer.Models();
    private final int[] ropes,crown;
    public DropForgePreview(boolean broad){this(broad,false);}
    public DropForgePreview(boolean broad,boolean rigged){this(broad,rigged?ForgePlan.rigged():null);}
    public DropForgePreview(boolean broad,ForgePlan.Roped rig){this.broad=broad;machine=rig==null?ForgePlan.exhibit(broad):rig.view();ropes=rig==null?new int[0]:rig.ropes();crown=rig==null?new int[0]:rig.crown();int s=broad?5:3;stand=new BenchStand(s,broad?5:3,-.5);}
    public ForgeFrame.Frame forge(){return machine.frame();}
    ResearchScene.Layout layout(){int s=broad?5:3;return new ResearchScene.Layout(142,23,s+.3f,ropes.length>0?6.6f:broad?5.4f:4.4f,broad?5.15f:3.15f);}
    BenchStand stand(){return stand;}
    public void panel(GuiGraphicsExtractor g,int x,int y,int w,int h,float phase){
        var area=new ScreenRectangle(x,y,w,h).transformAxisAligned(g.pose());var l=layout();float size=l.fit(area.width(),area.height(),142,23);
        g.submitPictureInPictureRenderState(new BenchRenderer.View(area,142,23,size,c->{stand.submit(c);draw(c,phase*40);}));
    }
    void draw(BenchRenderer.Canvas canvas,float tick){
        if(!baked.current())baked=new BenchRenderer.Models();var c=baked.on(canvas);
        machine.skin().forEach((p,s)->c.block(s,-p.getX(),p.getY(),-p.getZ(),1));
        var h=forge().head();var s=new HydroKinetics.State();s.forging=s.show=true;s.rigging=ropes;s.ropePath=crown;s.gearWheels=forge().pose();s.plateGauge=broad?2:1;
        double phase=Math.floorMod((long)tick,48)/48.;s.plateFlow=WorkshopMotion.reduced()?.67:phase<.7?phase/.7:phase<.9?1.-Math.pow((phase-.7)/.2,2):0.;
        s.gear=32;s.lightCoords=LightCoordsUtil.FULL_BRIGHT;var e=ResearchScene.observer(c).pos;
        s.eye=new SolidView(16*(e.x-.5),16*(e.y-.5-h.getY()),16*(e.z-.5));
        var p=c.pose();p.pushPose();p.rotateDegrees(Axis.YP,180);p.translate(-.5f,h.getY()-.5f,-.5f);HydroKinetics.draw(s,p,c.out());p.popPose();
    }
}
