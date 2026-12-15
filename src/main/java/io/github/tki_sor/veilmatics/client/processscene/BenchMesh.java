package io.github.tki_sor.veilmatics.client.processscene;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

/// Low-poly solids. Angles on a shaft run counter-clockwise in the front elevation.
final class BenchMesh {
    static final int IRON=0x354951, EDGE=0x789398, BASE=0x192932, GASKET=0x101B25,
            COPPER=0xCF8050, BRONZE=0x945036, HOT=0xFFAC4B, GILT=0xFFE294,
            JADE=0x56D9BE, AZURE=0x45BAC8, DEEP=0x205570, GLINT=0xC9F2EF, VIOLET=0xA779E8;
    static final double TAU = Math.PI*2;
    private final PoseStack.Pose pose;
    private final VertexConsumer vertices;
    private final double lookX, lookY, lookZ;

    BenchMesh(PoseStack.Pose pose,VertexConsumer vertices,float yaw,float pitch) {
        this.pose = pose;
        this.vertices = vertices;
        lookX = -Math.sin(Math.toRadians(yaw))*Math.cos(Math.toRadians(pitch));
        lookY = Math.sin(Math.toRadians(pitch));
        lookZ = Math.cos(Math.toRadians(yaw))*Math.cos(Math.toRadians(pitch));
    }

    /// Rotate the working plane for through-shafts running on the X axis.
    /// The visibility tests operate in the same local frame as the vertices.
    private BenchMesh(BenchMesh parent) {
        pose = parent.pose.copy();
        pose.rotateDegrees(Axis.YP,90);
        vertices = parent.vertices;
        lookX = -parent.lookZ;
        lookY = parent.lookY;
        lookZ = parent.lookX;
    }

    BenchMesh alongX() { return new BenchMesh(this); }

    static int shade(int color, double factor) {
        int a = color >>> 24;
        int red = (int)Math.clamp((color >> 16 & 255)*factor,0,255);
        int green = (int)Math.clamp((color >> 8 & 255)*factor,0,255);
        int blue = (int)Math.clamp((color & 255)*factor,0,255);
        return (a==0 ? 255 : a)<<24 | red<<16 | green<<8 | blue;
    }

    static int mix(int lo,int hi,double t) {
        t = Math.clamp(t,0,1);
        int r=(int)((lo>>16&255)*(1-t)+(hi>>16&255)*t);
        int g=(int)((lo>>8&255)*(1-t)+(hi>>8&255)*t);
        int b=(int)((lo&255)*(1-t)+(hi&255)*t);
        return r<<16 | g<<8 | b;
    }

    void vertex(int ink,double x,double y,double z) {
        vertices.addVertex(pose,(float)x,(float)y,(float)z).setColor(ink);
    }

    void cube(int ink,double x,double y,double z,double size) {
        block(ink,x,y,z,size,size,size);
    }

    void block(int ink,double x,double y,double z,double width,double height,double depth) {
        box(ink,x-width/2,y-height/2,z-depth/2,x+width/2,y+height/2,z+depth/2);
    }

    void box(int ink,double left,double low,double back,double right,double high,double front) {
        double x=lookX<0?left:right, y=lookY<0?low:high, z=lookZ<0?back:front;
        int color=shade(ink,lookY<0?.53:1.12);
        vertex(color,left,y,back); vertex(color,left,y,front);
        vertex(color,right,y,front); vertex(color,right,y,back);
        color=shade(ink,lookX<0?.94:.72);
        vertex(color,x,low,back); vertex(color,x,high,back);
        vertex(color,x,high,front); vertex(color,x,low,front);
        color=shade(ink,lookZ<0?.74:.9);
        vertex(color,left,low,z); vertex(color,left,high,z);
        vertex(color,right,high,z); vertex(color,right,low,z);
    }

    void shaft(int ink,double x,double y,double z,double radius,double length) {
        annulus(false,ink,x,y,z,radius,0,length);
    }

    void wheel(int ink,double x,double y,double z,double radius,double bore,double length) {
        annulus(false,ink,x,y,z,radius,bore,length);
    }

    void tank(int ink,double x,double y,double z,double radius,double height) {
        annulus(true,ink,x,y,z,radius,0,height);
    }

    void rim(int ink,double x,double y,double z,double radius,double bore,double height) {
        annulus(true,ink,x,y,z,radius,bore,height);
    }

    private void annulus(boolean vertical,int ink,double x,double y,double z,double outer,double bore,double length) {
        int segments=outer>.2 ? 20 : 12;
        double half=length*.5, end = (vertical ? lookY : lookZ) < 0 ? -half : half;
        double ax=1,ay=0;
        for (int i=1;i<=segments;i++) {
            double angle=i*TAU/segments,bx=Math.cos(angle),by=Math.sin(angle);
            double facing = (ax+bx)*lookX+(ay+by)*(vertical?lookZ:lookY);
            int color = shade(ink,.83-.09*(ax+bx)+(vertical?.05:.13)*(ay+by));
            if (facing>=0) {
                polar(vertical,color,x,y,z,outer*ax,outer*ay,-half);
                polar(vertical,color,x,y,z,outer*bx,outer*by,-half);
                polar(vertical,color,x,y,z,outer*bx,outer*by,half);
                polar(vertical,color,x,y,z,outer*ax,outer*ay,half);
            } else if (bore>0) {
                int inside=shade(color,.64);
                polar(vertical,inside,x,y,z,bore*ax,bore*ay,-half);
                polar(vertical,inside,x,y,z,bore*bx,bore*by,-half);
                polar(vertical,inside,x,y,z,bore*bx,bore*by,half);
                polar(vertical,inside,x,y,z,bore*ax,bore*ay,half);
            }
            int cap=shade(ink,vertical ? (end>0 ? 1.08 : .6) : .91);
            polar(vertical,cap,x,y,z,bore*ax,bore*ay,end);
            polar(vertical,cap,x,y,z,outer*ax,outer*ay,end);
            polar(vertical,cap,x,y,z,outer*bx,outer*by,end);
            polar(vertical,cap,x,y,z,bore*bx,bore*by,end);
            ax=bx;ay=by;
        }
    }

    private void polar(boolean vertical,int ink,double x,double y,double z,double u,double v,double d) {
        vertex(ink,x+u,y+(vertical?d:v),z+(vertical?v:d));
    }

    void spoke(int ink,double x,double y,double z,double angle,double from,double to,double width,double length) {
        double a=Math.cos(angle),b=Math.sin(angle),w=width*.5;
        double lo=z-length*.5,hi=z+length*.5;
        double x0=x+a*from-b*w,y0=y+b*from+a*w;
        double x1=x+a*to-b*w,y1=y+b*to+a*w;
        double x2=x+a*to+b*w,y2=y+b*to-a*w;
        double x3=x+a*from+b*w,y3=y+b*from-a*w;
        double front=lookZ>0?hi:lo;
        int face=shade(ink,.92);
        vertex(face,x0,y0,front); vertex(face,x1,y1,front);
        vertex(face,x2,y2,front); vertex(face,x3,y3,front);
        side(ink,x0,y0,x1,y1,lo,hi,-b,a);
        side(ink,x1,y1,x2,y2,lo,hi,a,b);
        side(ink,x2,y2,x3,y3,lo,hi,b,-a);
        side(ink,x3,y3,x0,y0,lo,hi,-a,-b);
    }

    private void side(int ink,double x0,double y0,double x1,double y1,double lo,double hi,double nx,double ny) {
        if (nx*lookX+ny*lookY < 0) return;
        int color=shade(ink,.84-.11*nx+.25*ny);
        vertex(color,x0,y0,lo);vertex(color,x0,y0,hi);
        vertex(color,x1,y1,hi);vertex(color,x1,y1,lo);
    }

    void ingot(int ink,double x,double y,double z,double size) {
        block(shade(ink,.72),x,y+.046*size,z,.37*size,.092*size,.235*size);
        block(ink,x,y+.108*size,z,.31*size,.038*size,.19*size);
        block(shade(ink,1.2),x,y+.132*size,z,.22*size,.016*size,.14*size);
    }

    void glassTube(int metal,double x0,double y0,double z0,double x1,double y1,double z1,
                   double radius,int fluid,double fill,double phase) {
        double x=x1-x0,y=y1-y0,z=z1-z0;
        double length=Math.abs(x)+Math.abs(y)+Math.abs(z);
        if (length < .001) return;
        double midX=x0+x*.5,midY=y0+y*.5,midZ=z0+z*.5;
        if (fill>0) {
            double bore = radius*.75;
            block(fluid,midX,midY-(1-fill)*bore,midZ,
                    x==0?2*bore:Math.abs(x), y==0?2*bore*fill:Math.abs(y), z==0?2*bore:Math.abs(z));
            if (phase>=0) {
                double t=phase-Math.floor(phase);
                cube(GLINT,x0+x*t,y0+y*t+bore*(fill-.7),z0+z*t,bore*1.64);
            }
        }
        for (int i=0;i<2;i++) {
            double xEnd=x0+i*x,yEnd=y0+i*y,zEnd=z0+i*z;
            block(metal,xEnd,yEnd,zEnd,x==0?2.6*radius:.72*radius,
                    y==0?2.6*radius:.72*radius,z==0?2.6*radius:.72*radius);
        }
        for (int sign=-1;sign<=1;sign+=2) {
            block(0x9BCFD4,midX+(x==0 ? .84*radius*sign:0),midY+(y==0?.85*radius*sign:0),
                    midZ+(z==0?.85*radius*sign:0),
                    x==0?.19*radius:Math.abs(x),y==0?.19*radius:Math.abs(y),z==0?.19*radius:Math.abs(z));
        }
    }
}
