package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import static io.github.tki_sor.veilmatics.client.LiquidMesh.*;

/// Three radial jaws index the same piece through four passes. A dry or
/// unpowered machine keeps the last funded angle, instead of animating idly.
final class RotaryCut {
    static void draw(VesselRenderer.State s,PoseStack p,SubmitNodeCollector out,CameraRenderState cam){
        if(!s.quartet)return;
        boolean fine=s.blockPos.distToCenterSqr(cam.pos)<22*22;
        p.pushPose();p.scale(.0625f,.0625f,.0625f);p.translate(8,6.4f,8);
        p.rotateDegrees(Axis.YP,360*Math.min(1,s.phase*2));
        out.submitCustomGeometry(p,RenderTypes.entitySolid(SPRITE),(pose,v)->{
            int l=s.lightCoords;float t=s.phase;
            int top=0xffbc9369,side=0xff996646,base=0xff674c40;
            volume(pose,v,l,-1,-.2f,-1,1,1.75f,1,0xffb1c1bb,0xff79929a,0xff4e646e);
            for(int i=0;i<4;i++){
                float r=2.55f,k=t*8-i;
                // Initially a solid copper blank; each pass exposes the slot behind a vane.
                if(k<.95f){
                    float h=1.55f-Math.clamp(k,0,1)*1.37f;
                    float x=i%2==0?-2.7f:.75f,z=i<2?-2.7f:.75f;
                    volume(pose,v,l,x,0,z,x+1.95f,h,z+1.95f,top,side,base);
                }
                if(i==0)volume(pose,v,l,.76f,.1f,-.75f,r,.85f,.34f,top,side,base);
                if(i==1)volume(pose,v,l,-.34f,.1f,.76f,.75f,.85f,r,top,side,base);
                if(i==2)volume(pose,v,l,-r,.1f,-.34f,-.76f,.85f,.75f,top,side,base);
                if(i==3)volume(pose,v,l,-.75f,.1f,-r,.34f,.85f,-.76f,top,side,base);
            }
            if(t>.52f){
                float rise=2.3f*(1-t);
                volume(pose,v,l,1.28f,1+rise,-2.28f,2.55f,2+rise,-.75f,0xff72938f,0xff476965,0xff31484a);
                if(fine)volume(pose,v,l,1.56f,2+rise,-1.8f,1.96f,2.18f+rise,-1.37f,0xffd3b97b,0xff93744e,0xff70553b);
            }
        });p.popPose();
    }
    private RotaryCut(){}
}
