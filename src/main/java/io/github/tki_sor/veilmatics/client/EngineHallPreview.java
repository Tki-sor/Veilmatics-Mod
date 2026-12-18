package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.EngineHallLayout;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.util.LightCoordsUtil;

/// Both players and the manual use legal spatial layouts. The real
/// crank, crosshead and rod mesh draw the installed cylinders in phase.
public final class EngineHallPreview {
    private final EngineHallLayout.Layout works;
    private final BenchStand stand;
    private final float centre;
    private BenchRenderer.Models baked=new BenchRenderer.Models();

    public EngineHallPreview(boolean large){
        works=EngineHallLayout.sample(large);
        centre=large?2:1;
        int size=large?5:3;
        stand=new BenchStand(size,size,-centre-.5);
    }

    public int cylinders(){return works.banks();}
    public int perWindow(){return works.perWindow();}
    public int singleLoad(){return works.teeth();}
    ResearchScene.Layout layout(){
        float size=works.large()?5.25f:3.25f;
        return new ResearchScene.Layout(137,29,size,size,size);
    }
    BenchStand stand(){return stand;}

    public void drawPanel(GuiGraphicsExtractor graphics,int x,int y,int w,int h,float turns){
        var area=new ScreenRectangle(x,y,w,h).transformAxisAligned(graphics.pose());
        var l=layout();
        float yaw=137,pitch=29;
        float size=l.fit(area.width(),area.height(),yaw,pitch);
        graphics.submitPictureInPictureRenderState(new BenchRenderer.View(area,yaw,pitch,size,canvas->{
            stand.submit(canvas);
            draw(canvas,turns*45);
        }));
    }

    void draw(BenchRenderer.Canvas canvas,float tick){
        if(!baked.current())baked=new BenchRenderer.Models();
        var c=baked.on(canvas);
        works.display().forEach((p,state)->c.block(state,-p.getX(),p.getY()-centre,-p.getZ(),1));
        var fitted=new HydroKinetics.State();
        fitted.show=fitted.reciprocating=true;
        fitted.engineAxis=works.axis();
        fitted.gearWheels=works.scene();
        fitted.gear=works.large()?5:3;
        fitted.gearTurns=WorkshopMotion.reduced()?0:tick/45.;
        fitted.lightCoords=LightCoordsUtil.FULL_BRIGHT;
        var eye=ResearchScene.observer(c).pos;
        fitted.eye=new SolidView(16*(eye.x-.5),16*(eye.y-.5+centre),16*(eye.z-.5));
        var pose=c.pose();
        pose.pushPose();
        pose.rotateDegrees(Axis.YP,180);
        pose.translate(-.5f,-.5f-centre,-.5f);
        HydroKinetics.draw(fitted,pose,c.out());
        pose.popPose();
    }
}
