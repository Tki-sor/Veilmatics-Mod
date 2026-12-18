package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;

/// The working cage runs in the actual open shaft at the two ports' X/Z. The
/// original item stays server-side; its public item model rides on the shelf.
final class PitFreightView {
    static void submit(VesselRenderer.State s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
        var d=s.down;float y=16*s.freightY+2;if(y>=s.mark)return;
        var eye=SolidView.facing(camera.pos.x-(s.blockPos.getX()+d.x()+.5),camera.pos.y-(s.blockPos.getY()+s.freightY+.5),
                camera.pos.z-(s.blockPos.getZ()+d.z()+.5),0,-1);
        pose.pushPose();pose.translate(d.x(),0,d.z());pose.scale(.0625f,.0625f,.0625f);
        out.submitCustomGeometry(pose,RenderTypes.entitySolid(LiquidMesh.SPRITE),(p,v)->{
            int light=s.freightLight;float ceiling=Math.min(s.mark,d.top()*16+14);
            if(y+8<ceiling)LiquidMesh.solid(eye,p,v,light,7.8f,y+7.5f,7.7f,8.2f,ceiling,8.17f,0xff848e90,0xff56696a,0xff354547);
            LiquidMesh.solid(eye,p,v,light,4.2f,y,4.3f,11.8f,y+.93f,11.7f,0xff5a7477,0xff3c555a,0xff2c4348);
            for(int i=0;i<2;i++){float x=i==0?4.25f:11.05f;LiquidMesh.solid(eye,p,v,light,x,y+.85f,7.47f,x+.7f,y+7,8.3f,0xffb38a62,0xff8e6849,0xff604b3d);}
            LiquidMesh.solid(eye,p,v,light,4.25f,y+6.85f,7.47f,11.75f,y+7.55f,8.3f,0xff93a4a2,0xff657979,0xff42575a);
        });pose.popPose();
        if(s.spare!=null){pose.pushPose();pose.translate(d.x()+.5,s.freightY+.34,d.z()+.5);pose.scale(.34f,.34f,.34f);
            s.spare.submit(pose,out,s.freightLight,OverlayTexture.NO_OVERLAY,0);pose.popPose();}
    }
}
