package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// The actual end rings project beyond the carriage cell. Reserve that
/// narrow annulus, not entire adjoining cells that may legitimately hold
/// cables, a platform edge, or a fixture outside the swept metal.
final class TipplerClearance {
    private record Edge(int along,int across,int up,VoxelShape sweep){}
    private static final List<Edge> X=edges(true),Z=edges(false);
    private TipplerClearance(){}
    private static List<Edge> edges(boolean x) {
        var result=new ArrayList<Edge>();
        for(int end:new int[]{-1,1})for(int side=-1;side<=1;side++)for(int h=0;h<=1;h++){
            double axial=.5+end*RotaryTippler.RING_STATION/16-end,depth=RotaryTippler.RING_LIP/16;
            double lo=Math.max(0,axial-depth),hi=Math.min(1,axial+depth);
            VoxelShape combined=Shapes.empty();
            for(int k=0;k<32;k++){
                double a=k*Math.TAU/32,b=(k+1)*Math.TAU/32;
                double amin=Double.POSITIVE_INFINITY,amax=Double.NEGATIVE_INFINITY;
                double ymin=amin,ymax=amax;
                for(double rad:new double[]{10.75/16,14.0/16})for(double t:new double[]{a,b}){
                    double u=.5+rad*Math.cos(t)-side,v=8.16/16+rad*Math.sin(t)-h;
                    amin=Math.min(amin,u);amax=Math.max(amax,u);
                    ymin=Math.min(ymin,v);ymax=Math.max(ymax,v);
                }
                double u=Math.max(0,amin),U=Math.min(1,amax),v=Math.max(0,ymin),V=Math.min(1,ymax);
                if(u>=U||v>=V||lo>=hi)continue;
                var part=x?Shapes.box(lo,v,u,hi,V,U):Shapes.box(u,v,lo,U,V,hi);
                combined=Shapes.or(combined,part);
            }
            if(!combined.isEmpty())result.add(new Edge(end,side,h,combined.optimize()));
        }
        return List.copyOf(result);
    }
    /// Kept for existing industrial-yard surveys that only need the end-ring verdict.
    static boolean open(ServerLevel world,BlockPos rail,BlockPos dock,Direction track){
        return ringBlock(world,rail,dock,track)==null;
    }
    static BlockPos ringBlock(ServerLevel world,BlockPos rail,BlockPos dock,Direction track){
        boolean x=track.getAxis()==Direction.Axis.X;
        for(var e:x?X:Z){
            var pos=rail.offset(x?e.along:e.across,e.up,x?e.across:e.along);
            if(pos.equals(dock))continue; // the terminal has two bearing recesses at its rail end
            var state=PowerCableBlock.loaded(world,pos);
            if(state==null)return pos;
            if(!state.isAir()&&Shapes.joinIsNotEmpty(e.sweep,state.getCollisionShape(world,pos),BooleanOp.AND))return pos;
        }
        return null;
    }
}
