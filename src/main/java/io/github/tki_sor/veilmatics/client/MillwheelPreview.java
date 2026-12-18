package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.MillwheelPlan;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.util.LightCoordsUtil;

/// Both examples are the playable builds used in the waterwheel trial,
/// including the shorter fore/aft buckets on the second rotor.
public final class MillwheelPreview {
    private final MillwheelPlan.Sample works;
    private final BenchStand stand;
    private final float xCentre; private final boolean wide;
    private BenchRenderer.Models baked=new BenchRenderer.Models();

    public MillwheelPreview(boolean large){
        works=MillwheelPlan.sample(large);
        wide=large;xCentre=large?1:0;
        int size=large?5:3;
        stand=new BenchStand(size,size,-size*.5);
    }

    public int rows(){return works.rows();}
    public int diameter(){return works.diameter();}
    public int perWindow(){return works.perWindow();}
    public int singleLoad(){return works.toothLimit();}
    ResearchScene.Layout layout(){
        float size=wide?5.25f:3.25f;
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
        works.skin().forEach((p,state)->c.block(state,-p.getX()+xCentre,p.getY(),-p.getZ(),1));
        var fitted=new HydroKinetics.State();
        fitted.show=fitted.overshot=true;
        fitted.engineAxis=net.minecraft.core.Direction.Axis.X;
        fitted.gearWheels=works.motion();
        fitted.gear=wide?5:3;
        fitted.gearTurns=WorkshopMotion.reduced()?0:tick/45.;
        fitted.lightCoords=LightCoordsUtil.FULL_BRIGHT;
        var eye=ResearchScene.observer(c).pos;
        fitted.eye=new SolidView(16*(eye.x-.5+xCentre),16*(eye.y-.5),16*(eye.z-.5));
        var pose=c.pose();
        pose.pushPose();
        pose.rotateDegrees(Axis.YP,180);
        pose.translate(-.5f-xCentre,-.5f,-.5f);
        HydroKinetics.draw(fitted,pose,c.out());
        pose.popPose();
    }
}
