package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;

/// The standing cast of the rear-supported press. X follows the accepted
/// main shaft and Z positive points into its actually installed back row.
/// Both X limits are real face coordinates; Y is each component's block
/// floor and Z its center. Nothing in this profile discovers a block or
/// extends a brace across a missing back cell.
public final class PortalCPressCastProfile {
    private PortalCPressCastProfile() {}

    public enum Finish { DARK, SHADOW, CAST, MACHINED, EDGE, BRONZE, OIL }
    public enum RearKind { FOOT, POST, BEAM }
    public record Rear(double x,double y,double z,RearKind kind) {}
    public record Cast(AABB box,Finish metal) {}

    /// Low layered die bed. The standing steel finishes immediately below
    /// the accepted die surface, not as a second deck above the transport.
    public static List<Cast> bed(double x0,double x1,double y,double z){
        var c=new ArrayList<Cast>();
        add(c,Finish.DARK,x0,y+.052,z-.433,x1,y+.234,z+.48);
        add(c,Finish.CAST,x0,y+.210,z-.471,x1,y+.308,z+.50);
        add(c,Finish.SHADOW,x0,y+.308,z-.416,x1,y+.748,z+.472);
        add(c,Finish.CAST,x0,y+.695,z-.458,x1,y+.844,z+.493);
        add(c,Finish.MACHINED,x0,y+.833,z-.482,x1,y+.983,z+.50);
        add(c,Finish.EDGE,x0,y+.963,z-.482,x1,y+.995,z-.437);
        // Cast skirt bars catch light at two different planes. They are
        // quiet, continuous accents, never one copper stripe per voxel.
        add(c,Finish.DARK,x0+.024,y+.340,z-.431,x1-.024,y+.427,z-.411);
        add(c,Finish.CAST,x0+.018,y+.638,z-.434,x1-.018,y+.704,z-.414);
        return List.copyOf(c);
    }

    public static final double CRANK_WINDOW_HALF=.23;
    public static final double HEAD_HALF=.46;
    /// Only the narrow rear carrier stays over empty shaft span. Each true
    /// die gets the forward casting, with open air around its paid eccentric
    /// and each moving pin. The outer flanges are outside its .475 envelope.
    public static List<Cast> head(double x0,double x1,double y,double z,List<Double> stations){
        var c=new ArrayList<Cast>();
        add(c,Finish.SHADOW,x0,y+.195,z+.483,x1,y+.888,z+.50);
        add(c,Finish.CAST,x0,y+.870,z+.373,x1,y+.982,z+.50);
        add(c,Finish.MACHINED,x0,y+.955,z+.424,x1,y+.998,z+.50);
        for(double x:stations.stream().distinct().sorted().toList()){
            double a=Math.max(x0,x-HEAD_HALF),b=Math.min(x1,x+HEAD_HALF);
            double s=Math.max(a,x-CRANK_WINDOW_HALF),t=Math.min(b,x+CRANK_WINDOW_HALF);
            cheek(c,a,s,y,z);
            cheek(c,t,b,y,z);
            // A genuinely continuous outer lip inside the scope of this head,
            // but no top roof over the centerline or the empty extension.
            add(c,Finish.MACHINED,a,y+.869,z-.468,b,y+.979,z-.380);
            add(c,Finish.EDGE,a,y+.947,z-.468,b,y+.987,z-.443);
        }
        return List.copyOf(c);
    }

    private static void cheek(List<Cast> c,double a,double b,double y,double z){
        if(b<=a)return;
        // A stepped nose descends at the front, then gets taller and wider
        // into the actual rear beam. The quarter of the head under each
        // machining rail is visibly a forged shoulder, not a floating roof.
        aroundBore(c,y,z,Finish.DARK,a,y+.091,z-.255,b,y+.247,z+.50);
        aroundBore(c,y,z,Finish.CAST,a,y+.234,z-.360,b,y+.352,z+.50);
        aroundBore(c,y,z,Finish.SHADOW,a,y+.347,z-.443,b,y+.825,z+.50);
        aroundBore(c,y,z,Finish.CAST,a,y+.778,z-.466,b,y+.935,z+.50);
        aroundBore(c,y,z,Finish.MACHINED,a,y+.879,z-.380,b,y+.984,z-.163);
        aroundBore(c,y,z,Finish.CAST,a,y+.358,z-.454,b,y+.511,z-.400);
    }

    private static void aroundBore(List<Cast> c,double floor,double spine,Finish f,
                                   double x0,double y0,double z0,double x1,double y1,double z1){
        final double bore=.092;
        double low=floor+.50-bore,high=floor+.50+bore,left=spine-bore,right=spine+bore;
        if(y0>=high||y1<=low||z0>=right||z1<=left){
            add(c,f,x0,y0,z0,x1,y1,z1);
            return;
        }
        add(c,f,x0,y0,z0,x1,low,z1);
        add(c,f,x0,high,z0,x1,y1,z1);
        add(c,f,x0,Math.max(y0,low),z0,x1,Math.min(y1,high),left);
        add(c,f,x0,Math.max(y0,low),right,x1,Math.min(y1,high),z1);
    }

    /// A single actual cell behind the bed or the head. A skipped low
    /// column cell remains a real opening all the way through the shell.
    public static List<Cast> rear(Rear cell,double bedY,double crownY){
        double x=cell.x(),y=cell.y(),z=cell.z();
        var c=new ArrayList<Cast>();
        switch(cell.kind()){
            case FOOT -> {
                add(c,Finish.DARK,x-.50,y+.046,z-.5,x+.50,y+.234,z+.477);
                add(c,Finish.CAST,x-.50,y+.215,z-.5,x+.50,y+.663,z+.450);
                add(c,Finish.SHADOW,x-.50,y+.655,z-.5,x+.50,y+.900,z+.411);
                add(c,Finish.MACHINED,x-.50,y+.894,z-.5,x+.50,y+.990,z+.369);
            }
            case BEAM -> {
                // The lower shoulder sits directly on the last real column.
                add(c,Finish.SHADOW,x-.50,y,z-.50,x+.50,y+.321,z+.414);
                add(c,Finish.CAST,x-.50,y+.310,z-.50,x+.50,y+.887,z+.465);
                add(c,Finish.CAST,x-.50,y+.738,z-.372,x+.50,y+.924,z+.485);
                add(c,Finish.MACHINED,x-.50,y+.866,z-.50,x+.50,y+.982,z+.420);
                add(c,Finish.EDGE,x-.50,y+.957,z+.306,x+.50,y+.991,z+.421);
            }
            case POST -> {
                // One continuous spine per actually stacked column; the
                // webs are behind the neck, not a second pair of front legs.
                add(c,Finish.SHADOW,x-.370,y,z-.306,x+.370,y+1,z+.424);
                add(c,Finish.CAST,x-.441,y,z+.156,x+.441,y+1,z+.427);
                add(c,Finish.MACHINED,x-.399,y,z+.396,x-.343,y+1,z+.472);
                add(c,Finish.MACHINED,x+.343,y,z+.396,x+.399,y+1,z+.472);
                add(c,Finish.CAST,x-.369,y,z-.379,x-.249,y+1,z-.286);
                add(c,Finish.CAST,x+.249,y,z-.379,x+.369,y+1,z-.286);
                if(y==bedY){
                    add(c,Finish.CAST,x-.458,y,z-.458,x+.458,y+.225,z+.465);
                    add(c,Finish.EDGE,x-.427,y+.179,z+.390,x+.427,y+.260,z+.472);
                    add(c,Finish.SHADOW,x-.422,y+.214,z-.409,x+.422,y+.431,z+.432);
                }
                if(y+1==crownY){
                    add(c,Finish.CAST,x-.390,y+.330,z-.381,x+.390,y+.713,z+.417);
                    add(c,Finish.SHADOW,x-.425,y+.650,z-.451,x+.425,y+1,z+.466);
                    add(c,Finish.MACHINED,x-.422,y+.842,z+.387,x+.422,y+1,z+.473);
                }
            }
        }
        return List.copyOf(c);
    }

    /// True local guides stop above the material. There are no guide posts
    /// where the player only installed empty structural span.
    public static List<Cast> guides(double x,double bedY,double crownY,double z){
        var c=new ArrayList<Cast>();
        double low=bedY+1.023,high=crownY+.239;
        for(int side:new int[]{-1,1}){
            double a=side<0?x-.414:x+.316,b=side<0?x-.316:x+.414;
            double q=side<0?b-.029:a+.006,w=side<0?b-.005:a+.028;
            add(c,Finish.SHADOW,a,low,z+.267,b,high,z+.465);
            add(c,Finish.MACHINED,q,low+.026,z+.267,w,high-.101,z+.365);
            add(c,Finish.CAST,a,high-.145,z+.267,b,high,z+.495);
            add(c,Finish.CAST,a,low+.017,z+.267,b,low+.111,z+.392);
        }
        return List.copyOf(c);
    }

    /// The caller supplies an interval only where the rear part actually
    /// exists. Both rendering and world/quote collision leave the same gap.
    public static List<Cast> guideSlice(double x,double bedY,double crownY,double z,double fromY,double toY){
        var c=new ArrayList<Cast>();
        for(var piece:guides(x,bedY,crownY,z)){
            var b=piece.box();
            add(c,piece.metal(),b.minX,Math.max(b.minY,fromY),b.minZ,b.maxX,Math.min(b.maxY,toY),b.maxZ);
        }
        return List.copyOf(c);
    }

    private static void add(List<Cast> c,Finish f,double a,double b,double d,double x,double y,double z){
        if(x>a&&y>b&&z>d)c.add(new Cast(new AABB(a,b,d,x,y,z),f));
    }
}
