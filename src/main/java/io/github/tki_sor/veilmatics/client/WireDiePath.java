package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.CellEnvelope;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.WireRun;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.Direction;

/// Reeve the die between two offset drums. The tail is routed only toward
/// the spindle actually working this window, never to an empty socket.
final class WireDiePath {
    private static final int IN=0xffab6c4c,OUT=0xffdb9668;
    private static final Direction[] FACES=Direction.values();
    private static final AssemblyGeometry.Plan DRAW=draw(false),STRIP=draw(true);
    private static final AssemblyGeometry.Plan[] TAILS=new AssemblyGeometry.Plan[6], PAY=new AssemblyGeometry.Plan[6];
    private static final int COILS=16;
    private static final AssemblyGeometry.Plan[] REEL=new AssemblyGeometry.Plan[COILS+1];
    static{for(int i=0;i<=COILS;i++) REEL[i]=paidStrip(i);
        for(Port face:Port.values()){TAILS[face.ordinal()]=tail(face);PAY[face.ordinal()]=incoming(face);}}
    static void show(VesselRenderer.State s,PoseStack p,SubmitNodeCollector o){
        if(WireRun.heads(s.recipe)==0||WireRun.payingOff(s.recipe))
            show(p,o,WireRun.strip(s.recipe)?STRIP:DRAW,s.lightCoords);
        if(WireRun.payingOff(s.recipe))for(int bits=s.payoff;bits!=0;bits&=bits-1){
            var face=CellEnvelope.port(s.facing,FACES[Integer.numberOfTrailingZeros(bits)]);
            show(p,o,PAY[face.ordinal()],s.lightCoords);
            var center=offset(face,0,0,2);
            p.pushPose();p.translate(center.x(),center.y(),center.z());
            if(face.y!=0)p.rotateDegrees(Axis.XP,-90*face.y);
            else if(face.x!=0)p.rotateDegrees(Axis.YP,90*face.x);
            else if(face.z<0)p.rotateDegrees(Axis.YP,180);
            show(p,o,REEL[Math.clamp(Math.round(s.phase*COILS),0,COILS)],s.lightCoords);p.popPose();
        }
        if(!WireRun.payingOff(s.recipe))for(int bits=s.band;bits!=0;bits&=bits-1){
            var face=CellEnvelope.port(s.facing,FACES[Integer.numberOfTrailingZeros(bits)]);
            show(p,o,TAILS[face.ordinal()],s.lightCoords);
        }
    }
    private static void show(PoseStack p,SubmitNodeCollector o,AssemblyGeometry.Plan plan,int light){
        MachineAssemblyView.world(p,o,plan,AssemblyGeometry.Mode.FORMED,true,4,light);
    }
    private static AssemblyGeometry.Point xyz(double x,double y,double z){return new AssemblyGeometry.Point(x,y,z);}
    private static AssemblyGeometry.Point px(double x,double z){return xyz(x/16,.492,z/16);}
    private static void link(AssemblyGeometry.Part p,int col,AssemblyGeometry.Point a,AssemblyGeometry.Point b,double width){
        p.beam(col,a,b,width,.015);
    }
    /// The exit leads pass through the die on its machined axis. The straight
    /// lead and each wrap share a tangent, so stock never crosses a drum.
    private static void wrap(AssemblyGeometry.Part p,int color,double width,double cx,double cz,int direction,
                             double x0,double z0,double x1,double z1){
        double r=2.82;
        double start=Math.atan2(z0-cz,x0-cx)+direction*Math.acos(r/Math.hypot(z0-cz,x0-cx));
        double end=Math.atan2(z1-cz,x1-cx)-direction*Math.acos(r/Math.hypot(z1-cz,x1-cx));
        double arc=(direction*(end-start)+2*Math.TAU)%Math.TAU;
        int facets=(int)Math.ceil(arc*8);
        var last=px(x0,z0);
        for(int i=0;i<=facets;i++){
            double t=start+direction*arc*i/facets;
            var point=px(cx+r*Math.cos(t),cz+r*Math.sin(t));link(p,color,last,point,width);last=point;
        }
        link(p,color,last,px(x1,z1),width);
    }
    private static AssemblyGeometry.Plan draw(boolean wide){
        var b=new AssemblyGeometry.Builder();var a=b.part("stock_reeved_through_drawing_die",AssemblyGeometry.Layer.WORKING);
        double w=wide?.044:.021;
        wrap(a,IN,w,4.7,11.35,1,7.9,15.85,8,9.55);
        link(a,IN,px(8,9.55),px(8,8),w);link(a,OUT,px(8,8),px(8,6.45),.017);
        wrap(a,OUT,.017,11.3,4.65,-1,8,6.45,8,.59);
        a.finish();return b.build();
    }
    /// One strip receipt unwinds from a flanged mandrel, not from two
    /// rotating copper bars. Its footprint and arbor do not shrink with it.
    /// Compute the exact lower common tangent of coil and pressure roller.
    private static AssemblyGeometry.Plan paidStrip(int i){
        var b=new AssemblyGeometry.Builder();var a=b.part("paid_strip_on_payoff",AssemblyGeometry.Layer.WORKING);
        double c=.70/16, w=2.55/16,core=1.27/16;
        double r=Math.sqrt(core*core+(1.-(double)i/(COILS+1))*(.25*.25-core*core));
        a.tube(0xffa96849,xyz(-w,c,c),xyz(w,c,c),r,core,20,true,true);
        if(r>core+.012){
            for(double x:new double[]{-w-.001,w+.001})
                a.tube(0xffbc815a,xyz(x-.0003,c,c),xyz(x+.0003,c,c),r-.003,Math.max(core,r-.011),20,true,true);
        }
        double cy=-2.44/16,cz=-6.06/16,rr=.69/16,dy=cy-c,dz=cz-c,l=Math.hypot(dy,dz);
        double h=(r-rr)/l,t=Math.sqrt(1-h*h);
        double ny=h*dy/l+t*dz/l,nz=h*dz/l-t*dy/l;
        var from=xyz(0,c+r*ny,c+r*nz);var end=xyz(0,cy+rr*ny,cz+rr*nz);
        // Cross-axis flat stock, physically as wide as the reel.
        a.beam(IN,from,end,2*w,.012);
        var lip=xyz(0,cy-rr,cz-.035);a.beam(IN,end,lip,2*w,.012);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Point offset(Port f,double u,double v,double w){
        return f.y==0?xyz(.5+u*f.z+w*f.x,.5+v,.5-u*f.x+w*f.z):
                xyz(.5+u,.5+w*f.y,.5-v*f.y);
    }
    private static AssemblyGeometry.Plan incoming(Port f){
        var b=new AssemblyGeometry.Builder();var a=b.part("ribbon_from_payoff_eye",AssemblyGeometry.Layer.WORKING);
        // The outside reel feeds the die, not the winding arbor in between.
        // Carry the strip along the side rail, outside the diameter of the spool.
        var reel=offset(f,0,-3.13/16,2-6.06/16-.035);var roller=offset(f,.41,-.211,1.46);
        var pass=offset(f,.384,-.211,.64);var bend=offset(f,.28,.18,.515);
        link(a,IN,reel,roller,.125);link(a,IN,roller,pass,.054);link(a,IN,pass,bend,.049);
        var eye=px(7.9,15.85);
        if(f==Port.FRONT){var edge=xyz(.946,.679,.025);link(a,IN,bend,edge,.044);
            var back=xyz(.946,.683,.966);link(a,IN,edge,back,.044);bend=back;}
        link(a,IN,bend,eye,.042);a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan tail(Port f){
        var b=new AssemblyGeometry.Builder();var a=b.part("reed_to_mandrel",AssemblyGeometry.Layer.WORKING);
        var start=px(8,.59);
        double x=.5+f.x,y=.5+f.y,z=.5+f.z;
        // Same transform as the arbor's own right-hand threading eye.
        var end=f.y==0?xyz(x+.225*f.z-.465*f.x,y+.213,z-.225*f.x-.465*f.z):
                xyz(x+.225,y-.465*f.y,z-.213*f.y);
        var elbow=f==Port.FRONT?xyz(.34,.61,.012):f==Port.REAR?xyz(.016,.692,.016):
                xyz(.5+f.x*.47,.652+f.y*.27,.078);
        link(a,OUT,start,elbow,.018);
        if(f==Port.REAR){var back=xyz(.016,.705,1.02);link(a,OUT,elbow,back,.018);elbow=back;}
        link(a,OUT,elbow,end,.018);a.finish();return b.build();
    }
}
