package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import static io.github.tki_sor.veilmatics.client.LiquidMesh.*;

/// Only the balanced drive collar moves, inside its fixed bearing housing.
/// Phase is accumulated from the Joules this motor actually delivered.
final class FeedMotorWheel {
    static void submit(VesselRenderer.State s,PoseStack p,SubmitNodeCollector out,CameraRenderState cam){
        p.pushPose();p.scale(.0625f,.0625f,.0625f);p.translate(8,8.5f,6.25f);
        p.rotateDegrees(Axis.ZP,s.phase);
        // The pulley is exposed through the front/roof grille. Draw all six
        // faces rather than culling in stationary world axes as it turns.
        out.submitCustomGeometry(p,RenderTypes.entitySolid(SPRITE),(pose,v)->{
            int l=s.lightCoords;
            for(int i=0;i<2;i++){
                if(i==0)volume(pose,v,l,-2.9f,-.48f,-.68f,2.9f,.48f,.15f,0xffbd9368,0xff886547,0xff5d4e40);
                else volume(pose,v,l,-.48f,-2.65f,-.6f,.48f,2.65f,.18f,0xff9cb0ae,0xff678186,0xff395861);
            }
            volume(pose,v,l,-.83f,-.83f,-.88f,.83f,.83f,.18f,0xffbac4bb,0xff74939a,0xff46616b);
        });p.popPose();
    }
    private FeedMotorWheel(){}
}
