package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.ArrayList;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/// Pitch, direction, elevation and phase come from the connected gears, not from a preset shape.
final class GearExhibit {
    static final Identifier SHEET=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"textures/block/gear_train.png");
    private record V(float x,float y,float z){}
    private record Face(V a,V b,V c,V d,float nx,float ny,float nz,KineticSkin ink,int color){}
    private static final class Wheel {
        final ArrayList<Face> faces=new ArrayList<>();
        final KineticSkin top,wall,web;
        Wheel(int pitch,boolean distant){
            boolean big=pitch==3;
            top=big?KineticSkin.cut(12,4,16,8):KineticSkin.cut(4,4,8,8);
            wall=big?KineticSkin.cut(8,4,12,8):KineticSkin.cut(0,4,4,8);
            web=big?KineticSkin.cut(12,12,16,16):KineticSkin.cut(8,12,12,16);
            double r=8*pitch,root=r-.95,inner=big?r-4.1:r-2.8,tip=r+.88;
            int teeth=8*pitch;
            int segments=distant?1:5;
            double[] t=distant?new double[]{-.5,.5}: new double[]{-.5,-.32,-.18,.18,.32,.5};
            double[] radii=distant?new double[]{r+.35,r+.35}:new double[]{root,root,tip,tip,root,root};
            float thick=big?1.4f:1.16f;
            for(int i=0;i<teeth;i++)for(int j=0;j<segments;j++){
                double a=(i+t[j])*Math.TAU/teeth,b=(i+t[j+1])*Math.TAU/teeth;
                V A=point(a,radii[j],thick),B=point(b,radii[j+1],thick),C=point(b,inner,thick),D=point(a,inner,thick);
                // Outside faces run clockwise from above. Submit counterclockwise seen from each exposed side.
                face(A,B,C,D,top);face(low(D,thick),low(C,thick),low(B,thick),low(A,thick),web);
                face(low(A,thick),low(B,thick),B,A,wall);
                if(!distant)face(low(C,thick),low(D,thick),D,C,web);
            }
            int spokes=big?6:4;
            for(int i=0;i<spokes;i++){
                double a=i*Math.TAU/spokes;box(a,-(big?1.55:1.05),-.72,1.1,big?1.55:1.05,.72,inner+.23,web);
            }
            box(0,-2,-1.45,-2,2,1.48,2,wall);
            if(!distant)box(0,-1,1.46,-1,1,1.78,1,top);
        }
        static V point(double a,double r,float h){return new V((float)(Math.sin(a)*r),h,(float)(Math.cos(a)*r));}
        static V low(V p,float h){return new V(p.x,-h,p.z);}
        static V rot(double a,double x,double y,double z){return new V((float)(Math.cos(a)*x+Math.sin(a)*z),(float)y,(float)(-Math.sin(a)*x+Math.cos(a)*z));}
        void box(double a,double x0,double y0,double z0,double x1,double y1,double z1,KineticSkin k){
            V p=rot(a,x0,y0,z0),q=rot(a,x1,y0,z0),r=rot(a,x1,y0,z1),s=rot(a,x0,y0,z1);
            V P=rot(a,x0,y1,z0),Q=rot(a,x1,y1,z0),R=rot(a,x1,y1,z1),S=rot(a,x0,y1,z1);
            face(P,S,R,Q,k);face(p,q,r,s,k);face(p,P,Q,q,k);face(s,r,R,S,k);face(s,S,P,p,k);face(q,Q,R,r,k);
        }
        void face(V a,V b,V c,V d,KineticSkin k){
            float x=b.x-a.x,y=b.y-a.y,z=b.z-a.z,u=c.x-a.x,v=c.y-a.y,w=c.z-a.z;
            float nx=y*w-z*v,ny=z*u-x*w,nz=x*v-y*u,unit=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);if(unit<.00001f)return;
            nx/=unit;ny/=unit;nz/=unit;int tint=Math.clamp((int)(185+51*ny-12*nz+12*nx),118,255);
            faces.add(new Face(a,b,c,d,nx,ny,nz,k,0xff000000|tint*0x10101));
        }
        void draw(PoseStack.Pose pose,VertexConsumer out,int light,double ex,double ey,double ez){
            for(Face f:faces){
                if((ex-f.a.x)*f.nx+(ey-f.a.y)*f.ny+(ez-f.a.z)*f.nz<=0)continue;
                emit(pose,out,light,f,f.a,false,false);emit(pose,out,light,f,f.b,true,false);
                emit(pose,out,light,f,f.c,true,true);emit(pose,out,light,f,f.d,false,true);
            }
        }
        static void emit(PoseStack.Pose pose,VertexConsumer out,int lm,Face f,V p,boolean tx,boolean ty){
            out.addVertex(pose,p.x,p.y,p.z).setColor(f.color).setUv(tx?f.ink.u1():f.ink.u0(),ty?f.ink.v1():f.ink.v0())
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(lm).setNormal(pose,f.nx,f.ny,f.nz);
        }
    }
    private static final Wheel SMALL=new Wheel(1,false),BIG=new Wheel(3,false),SMALL_FAR=new Wheel(1,true),BIG_FAR=new Wheel(3,true);
    static void draw(PoseStack.Pose fixed,VertexConsumer out,HydroKinetics.State s){
        int[] a=s.gearWheels;
        for(int i=0;i+4<a.length;i+=5){
            if(a[i+1]>s.gear)continue;
            int x=a[i]*16,y=a[i+1]*16,z=a[i+2]*16,pitch=a[i+3],motion=a[i+4];
            double ex=s.eye.x()-x,ey=s.eye.y()-y,ez=s.eye.z()-z,d=ex*ex+ey*ey+ez*ez;
            if(d>16*16*88*88)continue;
            boolean rev=(motion&1)!=0,far=d>16*16*32*32;
            int n=motion>>1;double ratio=Math.pow(3,Math.clamp(n,-12,12));
            double orientation=motion==io.github.tki_sor.veilmatics.server.GearHead.STILL_WHEEL?0:((rev?-s.gearTurns:s.gearTurns)*ratio+(rev?.5/(8*pitch):0.))%1;
            double angle=orientation*Math.TAU,co=Math.cos(angle),si=Math.sin(angle);
            var pose=fixed.copy();pose.translate(x,y,z);pose.rotateDegrees(Axis.YP,(float)(orientation*360));
            (pitch==3?(far?BIG_FAR:BIG):(far?SMALL_FAR:SMALL)).draw(pose,out,s.lightCoords,ex*co-ez*si,ey,ex*si+ez*co);
        }
    }
    private GearExhibit(){}
}
