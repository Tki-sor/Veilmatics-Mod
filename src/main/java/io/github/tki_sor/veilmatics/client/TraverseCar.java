package io.github.tki_sor.veilmatics.client;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.Direction;
import static io.github.tki_sor.veilmatics.client.LiquidMesh.*;

/// The carriage belongs to exactly one rail segment, not to every fixture.
final class TraverseCar {
    static void draw(VesselRenderer.State s,PoseStack p,SubmitNodeCollector out){
        p.pushPose();
        p.translate(.5f,.5f,.5f);
        float travel=Math.clamp(s.time/PowerWindow.TICKS,0,1);
        // A cross-slide may arrive from another axis. Interpolate in world
        // space before orienting the shoe, never diagonally through the casing.
        if(s.recipe>=4&&s.recipe<=9){
            var arrival=Direction.from3DDataValue(s.recipe-4);
            p.translate((travel-1)*arrival.getStepX(),(travel-1)*arrival.getStepY(),(travel-1)*arrival.getStepZ());
        }
        if(s.facing.getAxis()==Direction.Axis.Z)p.rotateDegrees(Axis.YP,90);
        if(s.facing.getAxis()==Direction.Axis.Y)p.rotateDegrees(Axis.ZP,90);
        float d=s.recipe==2?-1:s.recipe==3?1:0;
        if(s.facing.getAxis()==Direction.Axis.Z)d=-d;
        p.translate(d*(1-travel),0,0);p.scale(.0625f,.0625f,.0625f);
        out.submitCustomGeometry(p,RenderTypes.entitySolid(SPRITE),(pose,v)->{
            int l=s.lightCoords;
            int s1=0xff819ca4,s2=0xff4e6c78,s3=0xff2d444e,c1=0xffca9468,c2=0xffa06a48,c3=0xff674a3b;
            volume(pose,v,l,-3.0f,.8f,-5.4f,3.0f,2.7f,5.4f,s1,s2,s3);
            for(int i:new int[]{-1,1}){
                float z=i<0?-5.65f:3.45f;
                volume(pose,v,l,-3.35f,-1.45f,z,3.35f,1.7f,z+2.2f,c1,c2,c3);
            }
            volume(pose,v,l,-1.7f,2.65f,-2.4f,1.7f,4.8f,2.4f,s1,s2,s3);
            volume(pose,v,l,-.9f,4.75f,-.8f,.9f,6.1f,.8f,c1,c2,c3);
            volume(pose,v,l,-2.15f,2.71f,-4.4f,-.5f,2.99f,-3.55f,0xff81b5aa,0xff48746e,0xff284a46);
        });p.popPose();
    }
    private TraverseCar(){}
}
