package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.*;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.server.FormedBoring;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/// Looking through the actual bed's window, the operator sees its own partly
/// bored workpiece, rather than a loop running on every machine in the body.
final class BoringCut {
    static void read(ProcessBuffer bed,VesselRenderer.State s){
        float end=Math.clamp(bed.assemblyTicks()*.01f,0,1);
        s.recipe=bed.recipe();
        s.ejecting=s.active && (s.recipe==3 || s.recipe==7 || s.recipe==11 || s.recipe==15);
        s.quartet=(end>0 || s.active) && (s.recipe!=3 && s.recipe!=7 && s.recipe!=11 && s.recipe!=15 || s.ejecting)
                && (s.mode!=ProcessBuffer.NO_STOCK || bed.faultPort()==MachinePorts.Role.REAGENT);
        float a=s.active&&!WorkshopMotion.reduced()?Math.clamp(s.time/PowerWindow.TICKS,0,1):1;
        s.phase=Math.max(0,end-(1-a)*PowerWindow.TICKS/(float)(s.recipe>=13?FormedBoring.JACKET_TICKS:s.recipe>=9?FormedBoring.PUMP_TICKS:s.recipe>=5?FormedBoring.MILL_TICKS:FormedBoring.CYCLE));
        s.arrival=s.ejecting?a:0;
    }
    static void submit(VesselRenderer.State s,PoseStack p,SubmitNodeCollector out,CameraRenderState camera){
        if(s.recipe>=13){JacketCut.draw(s,p,out,camera);return;}
        if(s.recipe>=9){RotaryCut.draw(s,p,out,camera);return;}
        var eye=SolidView.facing(camera.pos.x-s.blockPos.getX()-.5,camera.pos.y-s.blockPos.getY()-.5,camera.pos.z-s.blockPos.getZ()-.5,0,-1);
        boolean fine=s.blockPos.distToCenterSqr(camera.pos)<22*22;
        p.pushPose();p.scale(1/16f,1/16f,1/16f);
        out.submitCustomGeometry(p,RenderTypes.entitySolid(SPRITE),(pose,v)->{
            int light=s.lightCoords;
            solid(eye,pose,v,light,11.6f,5.32f,11.82f,12.9f,5.54f,12.48f,s.pilot);
            if(!s.quartet)return;
            if(s.recipe>=5){
                // Plane the open die pocket along the ways; the two backing
                // rails and locating shank are fitted after the rough pass.
                float y=7.8f, cut=Math.min(1,s.phase*2);
                int h=0xff9db2b4,m=0xff637f89,k=0xff364f59;
                solid(eye,pose,v,light,4.7f,6.15f,5.4f,11.3f,y,6.2f,h,m,k);
                solid(eye,pose,v,light,4.7f,6.15f,9.8f,11.3f,y,10.6f,h,m,k);
                solid(eye,pose,v,light,4.7f,6.15f,6.2f,11.3f,6.7f,9.8f,h,m,k);
                float edge=4.7f+6.6f*cut;
                if(edge<11.29f)solid(eye,pose,v,light,edge,6.7f,6.2f,11.3f,y,9.8f,h,m,k);
                if(s.phase>.5f){
                    float rise=(1-s.phase)*2;
                    solid(eye,pose,v,light,5.6f,7.0f+rise,6.7f,10.45f,7.7f+rise,7.25f,h,m,k);
                    solid(eye,pose,v,light,5.6f,7.0f+rise,8.75f,10.45f,7.7f+rise,9.32f,h,m,k);
                }else if(fine){
                    solid(eye,pose,v,light,edge-.55f,7.0f,7.1f,edge+.55f,11.7f,8.9f,0xffc3b799,0xff8a7960,0xff514b3e);
                }
                return;
            }
            // The jaws hold the flat blank on the ways. The middle disappears
            // only as the cut reaches depth. The thin copper sleeve follows.
            float t=s.phase, z=8-1.35f*s.arrival;
            int hi=0xffb1c4c4,mid=0xff66858e,lo=0xff354d59;
            float h=6.33f,y=8.15f;
            solid(eye,pose,v,light,5.66f,h,z-2.28f,10.34f,y,z-1.14f,hi,mid,lo);
            solid(eye,pose,v,light,5.66f,h,z+1.14f,10.34f,y,z+2.28f,hi,mid,lo);
            solid(eye,pose,v,light,5.66f,h,z-1.14f,6.86f,y,z+1.14f,hi,mid,lo);
            solid(eye,pose,v,light,9.14f,h,z-1.14f,10.34f,y,z+1.14f,hi,mid,lo);
            if(!fine)return;
            if(t<.64f) solid(eye,pose,v,light,6.86f,h,z-1.14f,9.14f,Math.max(h+.02f,y-2.65f*t),z+1.14f,hi,mid,lo);
            if(t>FormedBoring.BORE_J/(float)FormedBoring.WORK_J){
                float insert=Math.max(0,1-(t-2f/3)*3)*1.15f;
                for(int edge=0;edge<4;edge++){
                    float x0=(edge==1?8.85f:6.86f), x1=(edge==0?7.15f:9.14f);
                    float z0=z+(edge==3?.85f:-1.14f), z1=z+(edge==2?-.85f:1.14f);
                    solid(eye,pose,v,light,x0,7.73f+insert,z0,x1,8.19f+insert,z1,0xffc69666,0xff94694c,0xff544235);
                }
            }
            // The drive pauses exactly at the paid phase; its cutting edge
            // stops rather than rotating using client wall-clock time.
            float dip=(float)Math.sin(Math.PI*Math.min(1,t*1.5f));
            float height=11.45f-2.84f*dip;
            solid(eye,pose,v,light,7.34f,height,z-.65f,8.66f,14.25f,z+.65f,0xff79979f,0xff476672,0xff2a424f);
            float twist=(float)Math.sin(48*t);
            solid(eye,pose,v,light,7.55f+.34f*twist,height-.82f,z-.35f,8.32f+.34f*twist,height+.18f,z+.36f,
                    0xffd9ba8f,0xff986b45,0xff644936);
        });p.popPose();
    }
    private BoringCut(){}
}
