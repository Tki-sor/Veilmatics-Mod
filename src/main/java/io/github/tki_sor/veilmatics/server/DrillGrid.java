package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.*;

/// A horizontal island of real guide plates inside one bridge's measured envelope.
/// Thin patterns take tube plates; a panel with area can locate a shore screen.
/// No rectangular bounding box is filled, and a paid datum is never silently reassigned.
record DrillGrid(Set<BlockPos> holes,Path tubes,Path screen){
    static final int SETUP=2000, TUBE_BORE=2500, SCREEN_BORE=2000, TUBE_FIT=2000, SCREEN_FIT=2500;
    static int holes(int job){return job==FormedBoring.TUBE_PLATE?2:job==FormedBoring.FILTER_PLATE?3:0;}
    static int feed(int job){return job==FormedBoring.TUBE_PLATE?TUBE_BORE:SCREEN_BORE;}
    static int bored(int job){return SETUP+holes(job)*feed(job);}
    static int cost(int job){return bored(job)+(job==FormedBoring.TUBE_PLATE?TUBE_FIT:SCREEN_FIT);}
    static boolean isJob(int job){return holes(job)>0;}
    record Path(int job,List<BlockPos> holes){
        Path{holes=List.copyOf(holes);}
        BlockPos target(BlockPos bed,int paid){return paid<SETUP||paid>=bored(job)?bed:holes.get((paid-SETUP)/feed(job));}
        int next(int paid){return paid<SETUP?SETUP:paid>=bored(job)?cost(job):SETUP+((paid-SETUP)/feed(job)+1)*feed(job);}
        void save(BlockPos bed,ValueOutput out){
            var xy=new int[holes.size()*2];for(int i=0;i<holes.size();i++){var q=holes.get(i);
                xy[i*2]=q.getX()-bed.getX();xy[i*2+1]=q.getZ()-bed.getZ();}out.putIntArray("drill_datums",xy);
        }
        static Path load(BlockPos bed,int job,ValueInput in){
            if(!isJob(job))return null;var xy=in.getIntArray("drill_datums").orElse(null);
            if(xy==null||xy.length!=DrillGrid.holes(job)*2)return null;
            var q=new ArrayList<BlockPos>();for(int i=0;i<xy.length;i+=2){
                int x=xy[i],z=xy[i+1];if(x< -VoxelPlant.PART_LIMIT||x>VoxelPlant.PART_LIMIT||z< -VoxelPlant.PART_LIMIT||z>VoxelPlant.PART_LIMIT)return null;
                var pos=bed.offset(x,0,z);if(pos.equals(bed)||q.contains(pos))return null;q.add(pos);
            }
            if(job==FormedBoring.FILTER_PLATE && area(q.get(0),q.get(1),q.get(2))==0)return null;
            return new Path(job,q);
        }
    }
    private static long area(BlockPos a,BlockPos b,BlockPos c){
        return Math.abs((long)(b.getX()-a.getX())*(c.getZ()-a.getZ())-(long)(b.getZ()-a.getZ())*(c.getX()-a.getX()));
    }
    boolean retains(Path path){return path!=null&&holes.containsAll(path.holes);}
    static Map<BlockPos,DrillGrid> fit(VoxelPlant.Snapshot s,PortalTraverse g){
        var result=new HashMap<BlockPos,DrillGrid>();var visited=new HashSet<BlockPos>();
        if(s.count(DrillJig.ROLE)<2)return Map.of();
        var seeds=new TreeSet<BlockPos>();for(var part:s.parts().values())if(DrillJig.ROLE.equals(part.role())&&g.inside(part.pos()))seeds.add(part.pos());
        for(var seed:seeds){
            if(!visited.add(seed))continue;
            var queue=new ArrayDeque<BlockPos>();queue.add(seed);var plates=new TreeSet<BlockPos>();var beds=new TreeSet<BlockPos>();
            while(!queue.isEmpty()){
                var p=queue.remove();plates.add(p);
                for(var d:Direction.Plane.HORIZONTAL){
                    if(!PortalTraverse.joint(s,p,d))continue;
                    var next=p.relative(d);if(g.seats.contains(next)&&s.parts().get(next).role().equals("fixture"))beds.add(next);
                    else if(seeds.contains(next)&&visited.add(next))queue.add(next);
                }
            }
            // A single bolted plate bed has one owner. Separate islands can be
            // staged on another bed, but two heads cannot both own one panel.
            if(beds.isEmpty()||plates.size()<2)continue;
            for(var bed:beds){if(result.containsKey(bed))continue;
                var a=plates.stream().min(Comparator.<BlockPos>comparingInt(bed::distManhattan).thenComparing(BlockPos::compareTo)).orElseThrow();
                var b=plates.stream().max(Comparator.<BlockPos>comparingInt(a::distManhattan).thenComparing(BlockPos::compareTo)).orElseThrow();
                var c=plates.stream().max(Comparator.<BlockPos>comparingLong(p->area(a,b,p)).thenComparing(BlockPos::compareTo)).orElseThrow();
                var tube=new Path(FormedBoring.TUBE_PLATE,List.of(a,b));
                var screen=area(a,b,c)==0?null:new Path(FormedBoring.FILTER_PLATE,List.of(a,b,c));
                result.put(bed,new DrillGrid(Set.copyOf(plates),tube,screen));break;
            }
        }
        return Map.copyOf(result);
    }
}
