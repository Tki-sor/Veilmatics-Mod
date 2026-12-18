package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.FormedBoring;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/// Only a funded, clamped workpiece is visible. Doing a second cut exposes
/// the other cheek; the stagger between journals is the point of the crank.
final class TurnCasting{
    static void draw(VesselRenderer.State s,PoseStack p,SubmitNodeCollector out){
        if(!s.tableBlank&&(s.workPaid<=0||!s.quartet||s.recipe%4==3))return;
        boolean wheel=s.tableBlank||s.recipe>=49,forged=s.recipe>=45&&!wheel,optic=s.recipe>=41&&s.recipe<45;
        p.pushPose();p.translate(.5,0,.5);p.rotateDegrees(Axis.YP,-s.tableAngle);if(s.tableX==0){if(s.tableZ>0)p.rotateDegrees(Axis.YP,-90);else if(s.tableSkew!=null&&s.tableSkew.length>0){int code=s.tableSkew[0];p.rotateDegrees(Axis.YP,-(float)Math.toDegrees(Math.atan2(io.github.tki_sor.veilmatics.server.TurnIndex.armZ(code),io.github.tki_sor.veilmatics.server.TurnIndex.armX(code))));}}
        p.scale(.0625f,.0625f,.0625f);
        out.submitCustomGeometry(p,RenderTypes.entitySolid(SPRITE),(m,v)->{
            int l=s.lightCoords,top=0xff91a5a7,edge=0xff536d74,dark=0xff314952,copper=0xffaf855d;
            if(wheel){
                RingBlank.submit(m,v,l,Math.min(24,s.workPaid*24/FormedBoring.rimWorkJ()));
            }else if(!optic){
                volume(m,v,l,-5.1f,16.8f,-1.0f,-2.2f,18.85f,1.0f,top,edge,dark);
                volume(m,v,l,-2.2f,16.35f,-1.45f,-1.05f,19.24f,2.83f,top,edge,dark);
                volume(m,v,l,-1.05f,17.0f,1.2f,1.1f,18.76f,2.82f,copper,edge,dark);
                if(forged||s.workPaid>=6000){
                    volume(m,v,l,1.1f,16.35f,-1.45f,2.24f,19.24f,2.83f,top,edge,dark);
                    volume(m,v,l,2.24f,16.8f,-1.0f,5.1f,18.85f,1.0f,top,edge,dark);
                }
            }else{
                int n=Math.min(4,1+s.workPaid/5000);float[] x={0,2.5f,0,-2.5f},z={-2.5f,0,2.5f,0};
                volume(m,v,l,-2.5f,16.5f,-2.5f,2.5f,17.6f,2.5f,0xff6b8b96,edge,dark);
                for(int i=0;i<n;i++)volume(m,v,l,x[i]-.65f,17.3f,z[i]-.65f,x[i]+.65f,19.6f,z[i]+.65f,copper,edge,dark);
                if(s.workPaid>=15000)volume(m,v,l,-1.55f,17.7f,-1.55f,1.55f,18.4f,1.55f,0xff9fc9c5,0xff57828b,dark);
            }
        });p.popPose();
    }
    private TurnCasting(){}
}
