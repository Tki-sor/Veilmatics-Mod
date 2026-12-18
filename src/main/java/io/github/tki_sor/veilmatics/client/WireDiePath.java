package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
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
    static{for(Port face:Port.values()){TAILS[face.ordinal()]=tail(face);PAY[face.ordinal()]=incoming(face);}}
    static void show(VesselRenderer.State s,PoseStack p,SubmitNodeCollector o){
        if(WireRun.heads(s.recipe)==0||WireRun.payingOff(s.recipe))
            show(p,o,WireRun.strip(s.recipe)?STRIP:DRAW,s.lightCoords);
        if(WireRun.payingOff(s.recipe))for(int bits=s.payoff;bits!=0;bits&=bits-1){
            var face=CellEnvelope.port(s.facing,FACES[Integer.numberOfTrailingZeros(bits)]);
            show(p,o,PAY[face.ordinal()],s.lightCoords);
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
    private static AssemblyGeometry.Point drum(double x,double z,double angle){
        double r=Math.toRadians(angle);return px(x+2.84*Math.cos(r),z+2.84*Math.sin(r));
    }
    private static void link(AssemblyGeometry.Part p,int col,AssemblyGeometry.Point a,AssemblyGeometry.Point b,double width){
        p.beam(col,a,b,width,.015);
    }
    private static AssemblyGeometry.Plan draw(boolean wide){
        var b=new AssemblyGeometry.Builder();var a=b.part("stock_reeved_through_drawing_die",AssemblyGeometry.Layer.WORKING);
        double w=wide?.041:.021;var q=px(7.9,15.85);
        for(int d=135;d<=315;d+=15){var n=drum(4.7,11.35,d);link(a,IN,q,n,w);q=n;}
        var die=px(7.98,8);link(a,IN,q,die,w);q=die;
        for(int d=135;d<=255;d+=15){var n=drum(11.3,4.65,d);link(a,OUT,q,n,.017);q=n;}
        link(a,OUT,q,px(8,.59),.017);a.finish();return b.build();
    }
    private static AssemblyGeometry.Point offset(Port f,double u,double v,double w){
        return f.y==0?xyz(.5+u*f.z+w*f.x,.5+v,.5-u*f.x+w*f.z):
                xyz(.5+u,.5+w*f.y,.5-v*f.y);
    }
    private static AssemblyGeometry.Plan incoming(Port f){
        var b=new AssemblyGeometry.Builder();var a=b.part("ribbon_from_payoff_eye",AssemblyGeometry.Layer.WORKING);
        // The outside reel feeds the die, not the winding arbor in between.
        // Carry the strip along the side rail, outside the diameter of the spool.
        var reel=offset(f,0,-.131,1.6);var roller=offset(f,.384,-.211,1.46);
        var pass=offset(f,.384,-.211,.64);var bend=offset(f,.28,.18,.515);
        link(a,IN,reel,roller,.054);link(a,IN,roller,pass,.054);link(a,IN,pass,bend,.049);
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
