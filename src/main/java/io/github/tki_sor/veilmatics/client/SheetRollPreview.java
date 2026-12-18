package io.github.tki_sor.veilmatics.client;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.*;
import io.github.tki_sor.veilmatics.server.BendingMillPlan;
import io.github.tki_sor.veilmatics.server.PlateRollGeometry;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.util.LightCoordsUtil;

/// Same layout solver, contact rails and animated sheet as a working mill.
public final class SheetRollPreview {
    private final BendingMillPlan.View machine;
    private final BenchStand stand;private final boolean broad;
    private BenchRenderer.Models baked=new BenchRenderer.Models();
    public SheetRollPreview(boolean broad){this.broad=broad;machine=BendingMillPlan.exhibit(broad);int s=broad?5:3;stand=new BenchStand(s,s,-.5);}
    public PlateRollGeometry.Die die(){return machine.die();}
    ResearchScene.Layout layout(){int s=broad?5:3;return new ResearchScene.Layout(141,32,s+.2f,2.5f,s+.2f);}
    BenchStand stand(){return stand;}
    public void panel(GuiGraphicsExtractor g,int x,int y,int w,int h,float phase){
        var area=new ScreenRectangle(x,y,w,h).transformAxisAligned(g.pose());var l=layout();float size=l.fit(area.width(),area.height(),141,32);
        g.submitPictureInPictureRenderState(new BenchRenderer.View(area,141,32,size,c->{stand.submit(c);draw(c,phase*40);}));
    }
    void draw(BenchRenderer.Canvas canvas,float tick){
        if(!baked.current())baked=new BenchRenderer.Models();var c=baked.on(canvas);
        int xc=broad?1:0,zc=broad?2:1;machine.skin().forEach((p,s)->c.block(s,-p.getX()+xc,p.getY(),-p.getZ()+zc,1));
        var s=new HydroKinetics.State();s.bending=s.show=true;s.gearWheels=machine.rails();s.gearTurns=WorkshopMotion.reduced()?0:tick/44.;
        s.plateFlow=WorkshopMotion.reduced()?.55:1.-Math.floorMod((long)tick,40)/40.;s.plateSheets=die().width();s.plateGauge=die().sleeve()?2:1;
        s.gear=5;s.lightCoords=LightCoordsUtil.FULL_BRIGHT;var e=ResearchScene.observer(c).pos;
        s.eye=new SolidView(16*(e.x-.5+xc),16*(e.y-.5),16*(e.z-.5+zc));
        var p=c.pose();p.pushPose();p.rotateDegrees(Axis.YP,180);p.translate(-.5f-xc,-.5f,-.5f-zc);HydroKinetics.draw(s,p,c.out());p.popPose();
    }
}
