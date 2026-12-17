package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/// Unadorned copper lengths, a square iron billet, and the open bore of the
/// completed bearing can be seen through the existing rollers. No GUI icons.
final class PortCargo {
    static void draw(VesselRenderer.State s,PoseStack p,SubmitNodeCollector out,CameraRenderState cam){
        p.pushPose();p.scale(.0625f,.0625f,.0625f);
        var eye=SolidView.facing(cam.pos.x-s.blockPos.getX()-.5,cam.pos.y-s.blockPos.getY()-.5,cam.pos.z-s.blockPos.getZ()-.5,0,-1);
        out.submitCustomGeometry(p,RenderTypes.entitySolid(SPRITE),(pose,v)->{
            int l=s.lightCoords,blank=s.recipe&3,strip=(s.recipe>>>2)&3;
            if(blank>0)solid(eye,pose,v,l,3.8f,5.3f,7.0f,7.45f,6.25f+blank*.65f,10.2f,0xffa2b3b6,0xff727f89,0xff42505b);
            if(strip>0){
                solid(eye,pose,v,l,8.2f,5.3f,9.4f,12.2f,5.95f,10.8f,0xffc28f61,0xffa46b48,0xff754834);
                if(strip==2)solid(eye,pose,v,l,8.55f,5.95f,9.4f,12.4f,6.57f,10.8f,0xffcb9566,0xffa46b48,0xff754834);
            }
            if((s.recipe&32)!=0)solid(eye,pose,v,l,7.6f,5.4f,8.0f,12.0f,6.5f,10.2f,0xffa9bac1,0xff728999,0xff4c626e);
            if((s.recipe&128)!=0){
                solid(eye,pose,v,l,5.75f,5.4f,4.0f,10.65f,7.25f,7.4f,0xff8ba7aa,0xff506e76,0xff364c57);
                solid(eye,pose,v,l,9.85f,6.1f,5.2f,11.35f,7.45f,6.5f,0xffbd9063,0xff936546,0xff694e3c);
            }
            if((s.recipe&64)!=0){
                solid(eye,pose,v,l,5.7f,5.4f,4.0f,10.4f,6.3f,7.2f,0xffaababc,0xff5f7983,0xff425763);
                solid(eye,pose,v,l,5.7f,6.3f,4.0f,6.4f,7.55f,7.2f,0xffb8c4c5,0xff79939b,0xff4c636f);
                solid(eye,pose,v,l,9.7f,6.3f,4.0f,10.4f,7.55f,7.2f,0xffb8c4c5,0xff79939b,0xff4c636f);
            }
            if((s.recipe&16)!=0){
                int hi=0xffc6bc9b,mid=0xff7d8f93,lo=0xff526368;
                solid(eye,pose,v,l,6.15f,5.6f,4.1f,9.85f,7.25f,5.15f,hi,mid,lo);
                solid(eye,pose,v,l,6.15f,5.6f,6.45f,9.85f,7.25f,7.5f,hi,mid,lo);
                solid(eye,pose,v,l,6.15f,5.6f,5.15f,7.15f,7.25f,6.45f,hi,mid,lo);
                solid(eye,pose,v,l,8.85f,5.6f,5.15f,9.85f,7.25f,6.45f,hi,mid,lo);
            }
        });p.popPose();
    }
    private PortCargo(){}
}
