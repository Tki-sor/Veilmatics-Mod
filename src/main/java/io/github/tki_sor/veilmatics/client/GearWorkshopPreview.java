package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.GearWorkshopLayout;
import net.minecraft.util.LightCoordsUtil;

/// The workshop opens at working distance. The large-wheel page lets you orbit
/// around a real compound train and follow its line shaft to a second floor.
final class GearWorkshopPreview {
    private final GearWorkshopLayout shop, switched;
    private final float cx,cy,cz;
    private final boolean belts;
    GearWorkshopPreview(boolean tall){this(tall,false);}
    GearWorkshopPreview(boolean tall,boolean selector){this(tall,selector,false);}
    GearWorkshopPreview(boolean tall,boolean selector,boolean belts){this.belts=belts;shop=belts?GearWorkshopLayout.belt():selector?GearWorkshopLayout.selector(false):GearWorkshopLayout.shop(tall);switched=selector?GearWorkshopLayout.selector(true):null;
        cx=belts?2f:1.5f;cy=tall?1.5f:.5f;cz=belts?1.5f:tall&&!selector?.5f:0;}
    ResearchScene.Layout layout(){if(belts)return new ResearchScene.Layout(147,27,5.5f,2.3f,4.5f);return new ResearchScene.Layout(142,shop.upstairs()?25:46,4.3f,shop.upstairs()?4.3f:2.2f,shop.upstairs()?4.3f:3.3f);}
    BenchStand stand(){return new BenchStand(belts?6:4,shop.upstairs()?4:3,-.5-cy);}
    void draw(BenchRenderer.Canvas canvas,float ticks){
        var poseForGear=switched!=null&&!WorkshopMotion.reduced()&&((int)ticks/80&1)==1?switched:shop;
        poseForGear.cells().forEach((p,s)->canvas.block(s,cx-p.getX(),p.getY()-cy,cz-p.getZ(),1));
        var view=new HydroKinetics.State();view.show=view.gearing=true;view.gear=4;
        view.gearWheels=poseForGear.wheels();view.gearTurns=WorkshopMotion.reduced()?0:ticks/90.;view.lightCoords=LightCoordsUtil.FULL_BRIGHT;
        var eye=ResearchScene.observer(canvas).pos;
        view.eye=new SolidView(16*(eye.x-.5+cx),16*(eye.y-.5+cy),16*(eye.z-.5+cz));
        var pose=canvas.pose();pose.pushPose();pose.rotateDegrees(Axis.YP,180);pose.translate(-.5f-cx,-.5f-cy,-.5f-cz);
        HydroKinetics.draw(view,pose,canvas.out());pose.popPose();
    }
}
