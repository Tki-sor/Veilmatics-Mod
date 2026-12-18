package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import net.minecraft.core.BlockPos;
import io.github.tki_sor.veilmatics.server.FlatBelt;
import io.github.tki_sor.veilmatics.server.GearHead;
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
        Wheel(KineticSkin cap,KineticSkin side,KineticSkin core){top=cap;wall=side;web=core;}
        static Wheel drum(boolean tension){
            var w=new Wheel(KineticSkin.cut(4,4,8,8),KineticSkin.cut(0,4,4,8),
                      tension?KineticSkin.cut(12,4,16,8):KineticSkin.cut(8,12,12,16));
            for(int i=0;i<16;i++){
                double a=i*Math.TAU/16,b=(i+1)*Math.TAU/16;
                var A=point(a,6.23,1.72f);var B=point(b,6.23,1.72f);var C=point(b,4.7,1.72f);var D=point(a,4.7,1.72f);
                w.face(A,B,C,D,w.top);w.face(low(A,1.72f),low(B,1.72f),B,A,w.wall);
                w.face(low(C,1.72f),low(D,1.72f),D,C,w.web);w.face(low(D,1.72f),low(C,1.72f),low(B,1.72f),low(A,1.72f),w.top);
            }
            for(int i=0;i<3;i++)w.box(i*Math.TAU/3,-.72,-.65,1.15,.72,.65,5.1,w.web);
            w.box(0,-1.4,-2.1,-1.4,1.4,2.05,1.4,w.top);
            w.box(0,-1.12,2.06,-.35,1.12,2.36,.35,w.web);
            return w;
        }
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
    private static final KineticSkin LEATHER=KineticSkin.cut(0,0,4,4), EDGE=KineticSkin.cut(4,8,8,12), SPLICE=KineticSkin.cut(12,4,16,8);
    private static final Wheel SHEAVE=Wheel.drum(false),TENSIONER=Wheel.drum(true);
    private record Run(Wheel shell,FlatBelt.Course loop,double[] offsets,double length,int motion){}
    // Per shape, never per frame. Preview shapes and in-world render states share the same immutable outline.
    private static final Map<int[],List<Run>> RIBBONS=Collections.synchronizedMap(new WeakHashMap<>());
    private static List<Run> wrap(int[] cells){
        var decks=new HashMap<Integer,Map<BlockPos,Boolean>>();var ratios=new HashMap<BlockPos,Integer>();
        for(int i=0;i+4<cells.length;i+=5)if(cells[i+3]<0){
            var p=new BlockPos(cells[i],cells[i+1],cells[i+2]);decks.computeIfAbsent(p.getY(),y->new HashMap<>()).put(p,cells[i+3]==-2);ratios.put(p,cells[i+4]);
        }
        var built=new ArrayList<Run>();
        for(var layer:decks.values()){
            var d=FlatBelt.fit(layer);if(!d.tight())continue;
            var mesh=new Wheel(EDGE,LEATHER,LEATHER);var chain=d.ribbon();double[] distance=new double[chain.size()+1];
            int code=ratios.get(d.corners().getFirst());
            for(int i=0;i<chain.size();i++){
                var a=chain.get(i);var b=chain.get((i+1)%chain.size());double len=Math.hypot(a.x()-b.x(),a.z()-b.z());
                plank(mesh,a.x()*16,a.z()*16,b.x()*16,b.z()*16,d.height()*16,.25f,1.14f,LEATHER,EDGE);
                distance[i+1]=distance[i]+len;
            }
            built.add(new Run(mesh,d,distance,distance[chain.size()],code));
        }
        return List.copyOf(built);
    }
    private static void plank(Wheel mesh,double x,double z,double u,double v,float y,float thickness,float height,KineticSkin side,KineticSkin cap){
        double dx=u-x,dz=v-z,len=Math.hypot(dx,dz);if(len<1e-6)return;
        float ox=(float)(dz*thickness/len),oz=(float)(-dx*thickness/len);
        V a=new V((float)x+ox,y+height,(float)z+oz),b=new V((float)u+ox,y+height,(float)v+oz),
          c=new V((float)u-ox,y+height,(float)v-oz),d=new V((float)x-ox,y+height,(float)z-oz);
        V A=new V(a.x,y-height,a.z),B=new V(b.x,y-height,b.z),C=new V(c.x,y-height,c.z),D=new V(d.x,y-height,d.z);
        mesh.face(d,c,b,a,cap);mesh.face(a,b,B,A,side);mesh.face(c,d,D,C,side);mesh.face(A,B,C,D,side);
    }
    private static void belt(PoseStack.Pose fixed,VertexConsumer out,HydroKinetics.State view){
        var runs=RIBBONS.computeIfAbsent(view.gearWheels,GearExhibit::wrap);
        for(var r:runs){
            var d=r.loop;if(d.height()>view.gear)continue;
            r.shell.draw(fixed,out,view.lightCoords,view.eye.x(),view.eye.y(),view.eye.z());
            // One honest brass clip rides the leather: the run's phase is paid angular travel, not wall time.
            int code=r.motion;double turns=code==io.github.tki_sor.veilmatics.server.GearHead.STILL_WHEEL?0:view.gearTurns*Math.pow(3,Math.clamp(code>>1,-12,12))*((code&1)==0?1:-1);
            double walk=(-turns*FlatBelt.R*Math.TAU)%r.length;if(walk<0)walk+=r.length;
            int ix=Arrays.binarySearch(r.offsets,walk);if(ix<0)ix=-ix-2;ix=Math.clamp(ix,0,r.offsets.length-2);
            var a=d.ribbon().get(ix);var b=d.ribbon().get((ix+1)%d.ribbon().size());
            double t=(walk-r.offsets[ix])/(r.offsets[ix+1]-r.offsets[ix]),x=16*(a.x()+(b.x()-a.x())*t),z=16*(a.z()+(b.z()-a.z())*t);
            double ex=view.eye.x()-x,ey=view.eye.y()-16*d.height(),ez=view.eye.z()-z;
            if(ex*ex+ey*ey+ez*ez>16*16*45*45)continue;
            var pose=fixed.copy();pose.translate((float)x,16*d.height(),(float)z);
            float ang=(float)Math.atan2(b.x()-a.x(),b.z()-a.z());pose.rotateDegrees(Axis.YP,(float)Math.toDegrees(ang));
            double co=Math.cos(ang),si=Math.sin(ang);
            KineticSkin.box(pose,out,view.lightCoords,new SolidView(ex*co-ez*si,ey,ex*si+ez*co),-.38f,-1.26f,-.68f,.38f,1.26f,.68f,SPLICE,EDGE);
        }
    }
    private static final Wheel SMALL=new Wheel(1,false),BIG=new Wheel(3,false),SMALL_FAR=new Wheel(1,true),BIG_FAR=new Wheel(3,true);
    private static final Wheel PINION_RISER=pinionRiser();
    private static Wheel pinionRiser(){
        var polished=KineticSkin.cut(4,4,8,8);
        var iron=KineticSkin.cut(0,4,4,8);
        var clasp=KineticSkin.cut(12,4,16,8);
        var w=new Wheel(polished,iron,clasp);
        // Wheel hub top is 1.48 texels above its center and the neighboring
        // shaft starts at the upper face (8 texels). All three pieces touch.
        for(int i=0;i<12;i++){
            double a=Math.TAU*i/12,b=Math.TAU*(i+1)/12;
            w.face(Wheel.point(a,1.4,1.40f),Wheel.point(b,1.4,1.40f),
                Wheel.point(b,1.4,8),Wheel.point(a,1.4,8),i%3==0?polished:iron);
            w.face(Wheel.point(a,1.55,1.46f),Wheel.point(b,1.55,1.46f),
                Wheel.point(b,1.55,2.24f),Wheel.point(a,1.55,2.24f),clasp);
        }
        return w;
    }
    static void draw(PoseStack.Pose fixed,VertexConsumer out,HydroKinetics.State s){
        int[] a=s.gearWheels;belt(fixed,out,s);
        for(int i=0;i+4<a.length;i+=5){
            if(a[i+1]>s.gear)continue;
            int x=a[i]*16,y=a[i+1]*16,z=a[i+2]*16,pitch=a[i+3],motion=a[i+4];
            boolean riser=pitch==GearHead.PINION_WITH_RISER;
            if(riser)pitch=1;
            double ex=s.eye.x()-x,ey=s.eye.y()-y,ez=s.eye.z()-z,d=ex*ex+ey*ey+ez*ez;
            if(d>16*16*88*88)continue;
            boolean rev=(motion&1)!=0,far=d>16*16*32*32;
            int n=motion>>1;double ratio=Math.pow(3,Math.clamp(n,-12,12));
            double orientation=motion==io.github.tki_sor.veilmatics.server.GearHead.STILL_WHEEL?0:((rev?-s.gearTurns:s.gearTurns)*ratio+(rev&&pitch>0?.5/(8*pitch):0.))%1;
            double angle=orientation*Math.TAU,co=Math.cos(angle),si=Math.sin(angle);
            var pose=fixed.copy();pose.translate(x,y,z);pose.rotateDegrees(Axis.YP,(float)(orientation*360));
            double localX=ex*co-ez*si,localZ=ex*si+ez*co;
            (pitch==-1?SHEAVE:pitch==-2?TENSIONER:pitch==3?(far?BIG_FAR:BIG):(far?SMALL_FAR:SMALL)).draw(pose,out,s.lightCoords,localX,ey,localZ);
            if(riser)PINION_RISER.draw(pose,out,s.lightCoords,localX,ey,localZ);
        }
    }
    private GearExhibit(){}
}
