package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.GearWorkshopLayout;
import net.minecraft.util.LightCoordsUtil;

/// The workshop opens at working distance. The large-wheel page lets you orbit
/// around a real compound train and follow its line shaft to a second floor.
final class GearWorkshopPreview {
    private final GearWorkshopLayout shop;
    private final float cx=1.5f,cy,cz;
    GearWorkshopPreview(boolean tall){shop=GearWorkshopLayout.shop(tall);cy=tall?1.5f:.5f;cz=tall?.5f:0;}
    ResearchScene.Layout layout(){return new ResearchScene.Layout(142,shop.upstairs()?25:46,4.3f,shop.upstairs()?4.3f:2.2f,shop.upstairs()?4.3f:3.3f);}
    BenchStand stand(){return new BenchStand(4,shop.upstairs()?4:3,-.5-cy);}
    void draw(BenchRenderer.Canvas canvas,float ticks){
        shop.cells().forEach((p,s)->canvas.block(s,cx-p.getX(),p.getY()-cy,cz-p.getZ(),1));
        var view=new HydroKinetics.State();view.show=view.gearing=true;view.gear=4;
        view.gearWheels=shop.wheels();view.gearTurns=WorkshopMotion.reduced()?0:ticks/90.;view.lightCoords=LightCoordsUtil.FULL_BRIGHT;
        var eye=ResearchScene.observer(canvas).pos;
        view.eye=new SolidView(16*(eye.x-.5+cx),16*(eye.y-.5+cy),16*(eye.z-.5+cz));
        var pose=canvas.pose();pose.pushPose();pose.rotateDegrees(Axis.YP,180);pose.translate(-.5f-cx,-.5f-cy,-.5f-cz);
        HydroKinetics.draw(view,pose,canvas.out());pose.popPose();
    }
}
