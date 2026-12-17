package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/// Two shortened glass ferrules sit in opposite saddles. The boring bar cuts the
/// seat from the side; copper collars close around it only once the seals arrive.
final class JacketCut {
    static void draw(VesselRenderer.State s,PoseStack p,SubmitNodeCollector out,CameraRenderState cam){
        if(!s.quartet)return;
        p.pushPose();p.scale(.0625f,.0625f,.0625f);
        float progress=s.phase,refund=s.ejecting?1.5f*s.arrival:0;
        out.submitCustomGeometry(p,RenderTypes.entitySolid(SPRITE),(pose,v)->{
            int l=s.lightCoords;float h=7.65f;
            int side=0xff55747a,base=0xff32464d,top=0xff799295;
            for(float z:new float[]{5.8f,9.1f})volume(pose,v,l,4.6f+refund,h,z,11.5f+refund,h+1.3f,z+1.05f,top,side,base);
            for(float x:new float[]{5.0f,10.45f}){
                volume(pose,v,l,x+refund,h+1.3f,6.1f,x+.76f+refund,h+2.52f,9.9f,0xff86b0b2,0xff47767e,0xff31545d);
                if(progress>.55f){
                    float drop=2.1f*(1-Math.clamp((progress-.55f)/.45f,0,1));
                    volume(pose,v,l,x-.25f+refund,h+2.15f+drop,5.84f,x+1.01f+refund,h+2.72f+drop,10.2f,0xffc3976a,0xff8e6849,0xff5c473c);
                }
            }
            if(progress<.58f){float z=2.65f+(float)Math.sin(Math.min(1,progress/.57f)*Math.PI)*3.6f;
                volume(pose,v,l,7.4f,8.55f,z,8.55f,9.45f,z+2.8f,0xffa5b2ae,0xff6f8589,0xff38535e);}
        });p.popPose();
    }
    private JacketCut(){}
}
