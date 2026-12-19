package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.Identifier;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.*;

/** Metric UVs for a cast vessel. UV units here are world blocks, not one material
 * swatch per polygon. Split only at the edges of the repeating sheet, at bake time. */
final class TurbineCastSurface {
    static final Identifier SHEET=Identifier.fromNamespaceAndPath("veilmatics","textures/entity/machinery/turbine_cast_steel.png");
    private static final int REPEAT=4; // 64 real texels across four blocks
    record Corner(Point point,double u,double v) {
        Corner cut(Corner b,double fraction){
            return new Corner(point.plus(b.point.minus(point).times(fraction)),
                    u+(b.u-u)*fraction,v+(b.v-v)*fraction);
        }
    }
    private TurbineCastSurface(){}
    static double span(Point a,Point b){return Math.sqrt(a.minus(b).lengthSquared());}

    /// Foundry-only steel, anchored to the cabinet/flank/sill of the local
    /// steam machinery. The broad casting never uses a bare silver swatch;
    /// the machine-built rim and edge pieces provide those accents.
    static int pressureInk(double rise,double cap,double normalY){
        if(rise<-.13)return 0xff384a54;
        if(rise<.127)return 0xff465e6a;
        if(normalY<.32)return rise>cap*.60?0xff536c78:0xff495f6c;
        if(rise<cap*.66)return 0xff5d7680;
        if(rise<cap*.92)return 0xff67818a;
        return 0xff6d858e;
    }

    /** Positive and negative shoulder arcs start from the same crown.
     * Their only UV seam is down the middle of the unseen underside. */
    static double[] shoulder(Point[] ring){
        int n=ring.length;double[] v=new double[n];
        for(int i=1;i<=n/2;i++)v[i]=v[i-1]+span(ring[i-1],ring[i]);
        for(int i=n-1;i>n/2;i--){int j=(i+1)%n;v[i]=v[j]-span(ring[j],ring[i]);}
        return v;
    }

    static void face(Part target,int tint,Point outward,Corner a,Corner b,Corner c,Corner d) {
        face(target,tint,outward,a,b,c,d,null);
    }
    static void face(Part target,int tint,Point outward,Corner a,Corner b,Corner c,Corner d,Point fillet) {
        var edge=b.point.minus(a.point);var leg=c.point.minus(a.point);
        double dot=(edge.y()*leg.z()-edge.z()*leg.y())*outward.x()
                +(edge.z()*leg.x()-edge.x()*leg.z())*outward.y()
                +(edge.x()*leg.y()-edge.y()*leg.x())*outward.z();
        var sides=dot>=0?List.of(a,b,c,d):List.of(b,a,d,c);
        double minU=Math.min(Math.min(a.u,b.u),Math.min(c.u,d.u)),maxU=Math.max(Math.max(a.u,b.u),Math.max(c.u,d.u));
        double minV=Math.min(Math.min(a.v,b.v),Math.min(c.v,d.v)),maxV=Math.max(Math.max(a.v,b.v),Math.max(c.v,d.v));
        for(int u=(int)Math.floor(minU/REPEAT);u<(int)Math.ceil(maxU/REPEAT);u++){
            double originU=u*REPEAT;
            var row=clip(clip(sides,originU,true,true),originU+REPEAT,true,false);
            for(int v=(int)Math.floor(minV/REPEAT);v<(int)Math.ceil(maxV/REPEAT);v++){
                double originV=v*REPEAT;
                var patch=clip(clip(row,originV,false,true),originV+REPEAT,false,false);
                if(patch.size()==4 && area(patch.get(0),patch.get(1),patch.get(2))){
                    emit(target,tint,originU,originV,patch.get(0),patch.get(1),patch.get(2),patch.get(3),fillet);
                }else for(int i=1;i+1<patch.size();i++){
                    var j=patch.get(0);var k=patch.get(i);var l=patch.get(i+1);
                    if(area(j,k,l))emit(target,tint,originU,originV,j,k,l,l,fillet);
                }
            }
        }
    }
    private static List<Corner> clip(List<Corner> initial,double bound,boolean u,boolean lower){
        if(initial.isEmpty())return initial;
        var result=new ArrayList<Corner>(initial.size()+1);var last=initial.getLast();
        double a=u?last.u:last.v;
        for(var point:initial){
            double b=u?point.u:point.v;
            if((a<bound&&b>bound)||(a>bound&&b<bound))result.add(last.cut(point,(bound-a)/(b-a)));
            if(lower?b>=bound:b<=bound)result.add(point);
            a=b;last=point;
        }
        return result;
    }
    private static boolean area(Corner a,Corner b,Corner c){
        var e=b.point.minus(a.point);var f=c.point.minus(a.point);
        double x=e.y()*f.z()-e.z()*f.y(),y=e.z()*f.x()-e.x()*f.z(),z=e.x()*f.y()-e.y()*f.x();
        return x*x+y*y+z*z>1e-14;
    }
    private static UV uv(Corner p,double u,double v){
        return new UV((float)Math.clamp((p.u-u)/REPEAT,0,1),(float)Math.clamp((p.v-v)/REPEAT,0,1));
    }
    private static void emit(Part p,int c,double u,double v,Corner a,Corner b,Corner d,Corner e,Point fillet){
        var paint=new FaceUV(uv(a,u,v),uv(b,u,v),uv(d,u,v),uv(e,u,v));
        if(fillet==null)p.quad(c,a.point,b.point,d.point,e.point,paint);
        else p.shadedQuad(c,a.point,b.point,d.point,e.point,paint,fillet);
    }
}
