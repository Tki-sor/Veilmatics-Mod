package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.BlockPos;

/// A taut belt wraps the outside of equal-sized sheaves, not the bounding rectangle
/// of the workshop. Intermediate sheaves trip only when the real belt touches them.
/// All geometry is in block units relative to the center of a shaft.
public final class FlatBelt {
    public static final double R=.375; public static final int REEL=16;
    public record Vertex(double x,double z){}
    public record Course(int height,List<BlockPos> corners,Set<BlockPos> touch,List<Vertex> ribbon,
                         int reels,double length) {
        public boolean tight(){return corners.size()>=2 && reels>0 && length<=REEL*reels+.00001;}
    }
    public static Course fit(Map<BlockPos,Boolean> shafts){
        var sorted=new ArrayList<>(shafts.keySet());
        sorted.sort(Comparator.<BlockPos>comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ));
        int h=sorted.isEmpty()?0:sorted.getFirst().getY();
        if(sorted.size()<2)return new Course(h,List.copyOf(sorted),Set.of(),List.of(),0,0);
        var lo=new ArrayList<BlockPos>();var hi=new ArrayList<BlockPos>();
        for(var p:sorted)append(lo,p);
        for(var p:sorted.reversed())append(hi,p);
        lo.removeLast();hi.removeLast();lo.addAll(hi);
        var touch=new HashSet<BlockPos>();var path=new ArrayList<Vertex>();
        double length=Math.TAU*R;
        int n=lo.size();
        for(int i=0;i<n;i++){
            var a=lo.get(i);var b=lo.get((i+1)%n);var prev=lo.get((i+n-1)%n);
            int dx=b.getX()-a.getX(),dz=b.getZ()-a.getZ();
            length+=Math.hypot(dx,dz);
            for(var p:sorted){
                if(cross(a,b,p)==0 && (long)(p.getX()-a.getX())*(p.getX()-b.getX())+(long)(p.getZ()-a.getZ())*(p.getZ()-b.getZ())<=0)touch.add(p);
            }
            // CCW in the x/z plane: the outer normal is (dz,-dx). Outline the arc
            // at the corner before continuing along the straight common tangent.
            var start=Math.atan2(-(a.getX()-prev.getX()),a.getZ()-prev.getZ());
            var end=Math.atan2(-dx,dz);
            double turn=end-start;while(turn<.000001)turn+=Math.TAU;
            int segments=Math.max(1,(int)Math.ceil(turn/(Math.PI/8)));
            for(int j=0;j<=segments;j++){
                double angle=start+j*turn/segments;
                path.add(new Vertex(a.getX()+R*Math.cos(angle),a.getZ()+R*Math.sin(angle)));
            }
        }
        int reels=0;for(var p:touch)if(Boolean.TRUE.equals(shafts.get(p)))reels++;
        return new Course(h,List.copyOf(lo),Set.copyOf(touch),List.copyOf(path),reels,length);
    }
    private static long cross(BlockPos a,BlockPos b,BlockPos c){return (long)(b.getX()-a.getX())*(c.getZ()-a.getZ())-(long)(b.getZ()-a.getZ())*(c.getX()-a.getX());}
    private static void append(ArrayList<BlockPos> hull,BlockPos p){
        while(hull.size()>1&&cross(hull.get(hull.size()-2),hull.getLast(),p)<=0)hull.removeLast();
        hull.add(p);
    }
    /// A diagonal crosses its true column boundaries; don't require the whole enclosed
    /// yard to be empty. Reject collisions even at shallow angles or right on a seam.
    public static Set<BlockPos> clearance(Course d){
        var free=new HashSet<BlockPos>();var ribbon=d.ribbon();
        for(int i=0;i<ribbon.size();i++){
            var a=ribbon.get(i);var b=ribbon.get((i+1)%ribbon.size());
            for(double radius:new double[]{-.025,.025}){
                double dx=b.x-a.x,dz=b.z-a.z,len=Math.hypot(dx,dz);
                if(len<.0000001)continue;
                double x=a.x+.5+dz*radius/len,z=a.z+.5-dx*radius/len;
                int cx=(int)Math.floor(x),cz=(int)Math.floor(z),ex=(int)Math.floor(x+dx),ez=(int)Math.floor(z+dz);
                int sx=Double.compare(dx,0.),sz=Double.compare(dz,0.);
                double tx=Math.abs(dx)<1e-10?Double.POSITIVE_INFINITY:((sx>0?cx+1:cx)-x)/dx;
                double tz=Math.abs(dz)<1e-10?Double.POSITIVE_INFINITY:((sz>0?cz+1:cz)-z)/dz;
                double stepX=1./Math.abs(dx),stepZ=1./Math.abs(dz);
                int budget=Math.abs(ex-cx)+Math.abs(ez-cz)+2;
                while(budget-->0){
                    free.add(new BlockPos(cx,d.height,cz));
                    if(cx==ex && cz==ez)break;
                    if((tx<=tz&&cx!=ex)||cz==ez){cx+=sx;tx+=stepX;}
                    else{cz+=sz;tz+=stepZ;}
                }
            }
        }
        free.removeAll(d.touch);return free;
    }
    private FlatBelt(){}
}
