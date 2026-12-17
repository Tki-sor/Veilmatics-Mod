package io.github.tki_sor.veilmatics.client;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/// One hanging skip and cable per actual shaft, carried above its own collar.
final class PitSkipView {
    static void submit(VesselRenderer.State s,PoseStack poses,SubmitNodeCollector out,CameraRenderState camera){
        float phase=s.phase;
        float ascent=phase<.72f?phase/.72f:phase<.80f?1:(1-phase)/.20f;
        float y=(float)(ascent*16*(s.pitLanding-.38));
        float top=s.towerLinks*16+2;
        float visible=Math.min(top,s.mark);if(y+2>visible)return;
        boolean full=phase>.025f&&phase<.77f;
        var eye=SolidView.facing(camera.pos.x-s.blockPos.getX()-.5,camera.pos.y-s.blockPos.getY()-.5-y/16,camera.pos.z-s.blockPos.getZ()-.5,0,-1);
        poses.pushPose();poses.scale(.0625f,.0625f,.0625f);
        out.submitCustomGeometry(poses,RenderTypes.entitySolid(LiquidMesh.SPRITE),(p,v)->{
            int light=s.crownLight;
            if(y+7<visible)LiquidMesh.solid(eye,p,v,light,7.72f,y+7,7.77f,8.25f,visible,8.22f,0xff778388,0xff4a565b,0xff283c41);
            LiquidMesh.solid(eye,p,v,light,4.3f,y+1.05f,4.9f,11.7f,y+4.9f,11.1f,0xff45636b,0xff31494e,0xff22343a);
            LiquidMesh.solid(eye,p,v,light,4.08f,y+4.83f,4.65f,11.92f,y+5.52f,11.35f,0xffa47a58,0xff8f6747,0xff604533);
            LiquidMesh.solid(eye,p,v,light,5.1f,y+5.5f,7.6f,5.8f,y+7.1f,8.4f,0xff819094,0xff5a6668,0xff404e52);
            LiquidMesh.solid(eye,p,v,light,10.2f,y+5.5f,7.6f,10.9f,y+7.1f,8.4f,0xff819094,0xff5a6668,0xff404e52);
            LiquidMesh.solid(eye,p,v,light,5.1f,y+7.05f,7.6f,10.9f,y+7.56f,8.4f,0xff97a4a1,0xff5a6668,0xff404e52);
            if(full){int a=s.vent?0xffb97f57:0xffa99b88,b=s.vent?0xff8f6146:0xff7f766b;
                LiquidMesh.solid(eye,p,v,light,5.49f,y+5.49f,5.77f,8.19f,y+6.39f,8.48f,a,b,0xff564b41);
                LiquidMesh.solid(eye,p,v,light,7.93f,y+5.49f,7.9f,10.5f,y+6.65f,10.36f,a,b,0xff564b41);}
        });poses.popPose();
    }
}
