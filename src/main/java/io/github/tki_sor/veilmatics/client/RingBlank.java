package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.texture.OverlayTexture;

/// Face-milling removes the valleys from a forged annulus; it does not add teeth to
/// the outside. Cache all 25 outlines. The finished wheel meshes with an actual
/// eight-tooth pinion, so each of the eight table positions cuts three teeth.
final class RingBlank {
    static final int TEETH=24,N=TEETH*4;
    private static final float[] X=new float[N],Z=new float[N];
    private static final float[][] R=new float[TEETH+1][N];
    static{
        for(int n=0;n<N;n++){
            double phi=n*Math.PI*2/N;X[n]=(float)Math.cos(phi);Z[n]=(float)Math.sin(phi);
            for(int cut=0;cut<=TEETH;cut++)R[cut][n]=n/4<cut&&(n%4==0||n%4==3)?18.1f:20.9f;
        }
    }
    static void submit(PoseStack.Pose m,VertexConsumer v,int light,int teeth){
        float[] radius=R[Math.clamp(teeth,0,TEETH)]; final float hole=15.2f,top=19.2f,base=17.2f;
        for(int i=0;i<N;i++){
            int j=(i+1)%N;float nx=(X[i]+X[j])*.5f,nz=(Z[i]+Z[j])*.5f;
            int crown=i/4<teeth?0xffadbdba:0xff798e94,wall=i/4<teeth?0xff70888c:0xff506770;
            vertex(m,v,light,i,hole,top,0,1,0,crown);vertex(m,v,light,j,hole,top,0,1,0,crown);
            vertex(m,v,light,j,radius[j],top,0,1,0,crown);vertex(m,v,light,i,radius[i],top,0,1,0,crown);
            vertex(m,v,light,i,radius[i],base,nx,0,nz,wall);vertex(m,v,light,i,radius[i],top,nx,0,nz,wall);
            vertex(m,v,light,j,radius[j],top,nx,0,nz,wall);vertex(m,v,light,j,radius[j],base,nx,0,nz,wall);
            vertex(m,v,light,j,hole,base,-nx,0,-nz,0xff41565e);vertex(m,v,light,j,hole,top,-nx,0,-nz,0xff41565e);
            vertex(m,v,light,i,hole,top,-nx,0,-nz,0xff41565e);vertex(m,v,light,i,hole,base,-nx,0,-nz,0xff41565e);
        }
    }
    private static void vertex(PoseStack.Pose m,VertexConsumer v,int l,int n,float r,float y,float nx,float ny,float nz,int color){
        v.addVertex(m,X[n]*r,y,Z[n]*r).setColor(color).setUv(LiquidMesh.WHITE,LiquidMesh.WHITE)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(l).setNormal(m,nx,ny,nz);
    }
    private RingBlank(){}
}
