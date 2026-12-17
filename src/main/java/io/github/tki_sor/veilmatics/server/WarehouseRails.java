package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/// A stacker joins the real axial rails of an aisle. One trolley at a time
/// per independently connected aisle; shelves and gates aren't through routes.
final class WarehouseRails {
    private static final Direction[] FACES=Direction.values();
    record Aisle(BlockPos first) {}
    record Route(Aisle aisle,List<BlockPos> points) {
        int duration(){return Math.max(10,4+4*(points.size()-1));}
    }
    private record Step(@Nullable BlockPos from,int distance,Aisle aisle){}
    private final Map<BlockPos,VoxelPlant.Part> pieces=new HashMap<>();
    private final Map<BlockPos,Aisle> live=new HashMap<>();
    private final Map<BlockPos,Map<BlockPos,Step>> grids=new HashMap<>();
    final boolean installed;
    final int count;

    WarehouseRails(VoxelPlant.Snapshot shape){
        boolean hasRails=false;
        for(var part:shape.parts().values()){
            if(part.role().equals(WarehouseBlock.TRACK)){pieces.put(part.pos(),part);hasRails=true;}
            if(part.role().equals(WarehouseBlock.DRIVE))pieces.put(part.pos(),part);
        }
        installed=hasRails;
        if(!installed){count=0;return;}
        var seen=new HashSet<BlockPos>();
        int aisles=0;
        for(var first:new TreeSet<>(pieces.keySet())){
            if(!seen.add(first))continue;
            var queue=new ArrayDeque<BlockPos>();var group=new ArrayList<BlockPos>();
            boolean track=false,drive=false,gate=false,shelf=false;
            queue.add(first);
            while(!queue.isEmpty()){
                var p=queue.remove();group.add(p);
                if(pieces.get(p).role().equals(WarehouseBlock.TRACK))track=true;else drive=true;
                for(var d:FACES){
                    var q=p.relative(d);
                    if(through(p,q,d)&&seen.add(q))queue.add(q);
                    var part=shape.parts().get(q);
                    if(part==null)continue;
                    if(part.role().equals(WarehouseBlock.STORAGE))shelf=true;
                    if(part.role().equals(WarehouseBlock.GATE)&&part.exposed(part.state().getValue(WarehouseBlock.Port.FACING)))gate=true;
                }
            }
            if(track&&drive&&gate&&shelf){
                var lane=new Aisle(first);
                group.forEach(p->live.put(p,lane));++aisles;
            }
        }
        count=aisles;
    }
    private boolean through(BlockPos p,BlockPos q,Direction d){
        return along(pieces.get(p),d.getAxis())&&along(pieces.get(q),d.getAxis());
    }
    private static boolean along(VoxelPlant.@Nullable Part part,Direction.Axis a){
        return part!=null&&(part.role().equals(WarehouseBlock.DRIVE)||part.state().getValue(WarehouseBlock.Track.AXIS)==a);
    }
    /// One predecessor grid per gate, instead of storing all shelf-to-gate paths.
    private Map<BlockPos,Step> network(BlockPos gate){
        return grids.computeIfAbsent(gate,entry->{
            var queue=new ArrayDeque<BlockPos>();var grid=new HashMap<BlockPos,Step>();
            for(var d:FACES){
                var p=entry.relative(d);var aisle=live.get(p);
                if(aisle!=null){queue.add(p);grid.put(p,new Step(null,1,aisle));}
            }
            while(!queue.isEmpty()){
                var p=queue.remove();var s=grid.get(p);
                for(var d:FACES){
                    var q=p.relative(d);
                    if(through(p,q,d)&&!grid.containsKey(q)){grid.put(q,new Step(p,s.distance()+1,s.aisle()));queue.add(q);}
                }
            }
            return grid;
        });
    }
    boolean reachable(BlockPos gate,BlockPos shelf,Set<Aisle> reserved){
        var grid=network(gate);
        for(var d:FACES){
            var step=grid.get(shelf.relative(d));
            if(step!=null&&!reserved.contains(step.aisle()))return true;
        }
        return false;
    }
    @Nullable Route route(BlockPos gate,BlockPos shelf,Set<Aisle> reserved){
        var grid=network(gate);Step best=null;BlockPos end=null;
        for(var d:FACES){
            var p=shelf.relative(d);var s=grid.get(p);
            if(s!=null&&!reserved.contains(s.aisle())&&(best==null||s.distance()<best.distance())){best=s;end=p;}
        }
        if(best==null)return null;
        var path=new ArrayList<BlockPos>();path.add(shelf);
        while(end!=null){path.add(end);end=grid.get(end).from();}
        path.add(gate);
        return new Route(best.aisle(),List.copyOf(path.reversed()));
    }
    @Nullable Aisle aisle(List<BlockPos> path){
        if(path.size()<3)return null;
        int end=path.size()-1;
        if(path.get(0).distManhattan(path.get(1))!=1||path.get(end).distManhattan(path.get(end-1))!=1)return null;
        var first=live.get(path.get(1));
        if(first==null)return null;
        for(int i=2;i<end;i++){
            var p=path.get(i-1);var q=path.get(i);
            Direction d=null;
            for(var face:FACES)if(p.relative(face).equals(q)){d=face;break;}
            if(d==null||!first.equals(live.get(q))||!through(p,q,d))return null;
        }
        return first;
    }
}
