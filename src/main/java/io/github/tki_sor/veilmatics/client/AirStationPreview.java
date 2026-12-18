package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.AirStationLayout;
import io.github.tki_sor.veilmatics.server.PneumaticBlock;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;

/// A rotated research cutaway uses the same tank endcaps, shaft hardware and
/// crossheads a player gets by building the specimen on site.
final class AirStationPreview {
    private final AirStationLayout.Layout works;
    private final float center;
    AirStationPreview(boolean hall){works=AirStationLayout.sample(hall);center=hall?2:1;}
    ResearchScene.Layout layout(){float n=works.hall()?5.25f:3.25f;return new ResearchScene.Layout(137,28,n,n,n);}
    BenchStand stand(){int n=works.hall()?5:3;return new BenchStand(n,n,-center-.5);}
    void draw(BenchRenderer.Canvas c,float ticks){
        var camera=ResearchScene.observer(c).pos;
        works.display().forEach((p,b)->{
            c.block(b,-p.getX(),p.getY()-center,-p.getZ(),1);
            if(!(b.getBlock() instanceof PneumaticBlock.Port))return;
            var s=new HydroKinetics.State();s.pneumatic=s.show=true;s.lightCoords=LightCoordsUtil.FULL_BRIGHT;
            var dir=b.getValue(PneumaticBlock.Port.FACING);s.yaw=dir==Direction.EAST?-90:dir==Direction.WEST?90:dir==Direction.SOUTH?180:0;
            double a=Math.toRadians(s.yaw),dx=16*(camera.x-.5-p.getX()),dz=16*(camera.z-.5-p.getZ());
            s.eye=new SolidView(Math.cos(a)*dx-Math.sin(a)*dz,16*(camera.y-.5+center-p.getY()),Math.sin(a)*dx+Math.cos(a)*dz);
            s.turns=WorkshopMotion.reduced()?0:(ticks/28f)%1;
            var pose=c.pose();pose.pushPose();pose.rotateDegrees(Axis.YP,180);pose.translate(p.getX()-.5f,p.getY()-.5f-center,p.getZ()-.5f);
            HydroKinetics.draw(s,pose,c.out());pose.popPose();
        });
    }
}
