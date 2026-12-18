package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// The wet cross-section is the union of the continuous guide lines, not a bounding rectangle.
/// Concave widths, natural stone banks, offset docks and arbitrary frame walks are all legal.
final class LockCourses {
    static final int LIMIT=16,MAX_WIDTH=12,MB=1000,PARCELS=4;
    record Face(BlockPos block,Direction out){BlockPos outside(){return block.relative(out);}BlockPos inside(){return block.relative(out.getOpposite());}}
    record Run(Face lower,Face upper,Face intake,Face drain,List<Face> balancing,List<BlockPos> floor,int rise,@Nullable BlockPos weighbridge,@Nullable Face backLow,@Nullable Face backHigh){
        int full(){return MB*rise*floor.size();}
        long signature(){long h=0x1cebd83L;for(var f:List.of(lower,upper,intake,drain))h=(h*31+f.block.asLong())*7+f.out.ordinal();for(var p:floor)h=h*31+p.asLong();return h;}
        boolean clear(ServerLevel l,int low,int high){
            for(var p:floor)for(int dh=low;dh<=high;dh++){
                var at=p.above(dh);var s=PowerCableBlock.loaded(l,at);if(s==null||!s.isAir())return false;
            }
            return true;
        }
        boolean sealed(ServerLevel l,int y){
            for(var p:floor){
                var at=p.above(y);
                if(y==0&&!retains(l,at.below(),Direction.UP))return false;
                for(var side:Direction.Plane.HORIZONTAL)if(!floor.contains(p.relative(side))&&!retains(l,at.relative(side),side.getOpposite()))return false;
            }return true;
        }
        private static boolean retains(ServerLevel l,BlockPos p,Direction wall){
            var s=PowerCableBlock.loaded(l,p);if(s==null)return false;
            if(s.getBlock() instanceof VoxelPlantBlock plant)return plant.family()==null||plant instanceof CanalLift;
            return s.isFaceSturdy(l,p,wall);
        }
    }
    private static List<Face> ports(VoxelPlant.Snapshot s,String role){
        return s.parts().values().stream().filter(part->part.role().equals(role)).map(p->new Face(p.pos(),p.state().getValue(CanalLift.FACING))).sorted(Comparator.<Face>comparingInt(f->f.block.getY()).thenComparing(Face::block)).toList();
    }
    static @Nullable Run find(VoxelPlant.Snapshot s){
        if(!s.formed())return null;
        var land=ports(s,"landing");var valves=ports(s,"sluice");if(land.size()!=2||valves.size()<2)return null;
        var lo=land.getFirst();var hi=land.getLast();int base=lo.block.getY(),rise=hi.block.getY()-base;
        if(rise<1||rise>LIMIT||valves.getFirst().block.getY()!=base||valves.getLast().block.getY()!=base+rise)return null;
        if(valves.stream().filter(v->v.block.getY()==base).count()!=1||valves.stream().filter(v->v.block.getY()==base+rise).count()!=1)return null;
        var courses=new TreeMap<BlockPos,BitSet>();for(var guide:ports(s,"guide")){
            var at=guide.outside();int y=at.getY()-base;if(y<0||y>rise)return null;
            var floor=new BlockPos(at.getX(),base,at.getZ());courses.computeIfAbsent(floor,k->new BitSet()).set(y);
        }
        if(courses.isEmpty()||courses.size()>MAX_WIDTH)return null;
        for(var line:courses.values())if(line.nextClearBit(0)<=rise)return null;
        var shores=new ArrayList<>(valves);shores.add(lo);shores.add(hi);
        for(var dock:shores){
            var at=dock.inside();if(!courses.containsKey(new BlockPos(at.getX(),base,at.getZ()))||s.parts().containsKey(dock.outside()))return null;
        }
        // Reject isolated lift pockets masquerading as a single wide deck.
        var visited=new HashSet<BlockPos>();var queue=new ArrayDeque<BlockPos>();queue.add(courses.firstKey());visited.add(courses.firstKey());
        while(!queue.isEmpty()){var p=queue.remove();for(var d:Direction.Plane.HORIZONTAL){var q=p.relative(d);if(courses.containsKey(q)&&visited.add(q))queue.add(q);}}
        if(visited.size()!=courses.size())return null;
        var scale=lo.block.below();var part=s.parts().get(scale);
        var returns=ports(s,"backhaul");Face backLo=null,backHi=null;
        if(returns.size()==2&&returns.getFirst().block.getY()==base&&returns.getLast().block.getY()==base+rise){
            boolean connected=true;for(var f:returns){var q=f.inside();if(!courses.containsKey(new BlockPos(q.getX(),base,q.getZ()))||s.parts().containsKey(f.outside()))connected=false;}
            if(connected){backLo=returns.getFirst();backHi=returns.getLast();}
        }
        return new Run(lo,hi,valves.getLast(),valves.getFirst(),List.copyOf(valves.subList(1,valves.size()-1)),List.copyOf(courses.keySet()),rise,part!=null&&part.role().equals("scale")?scale:null,backLo,backHi);
    }
    private LockCourses(){}
}
