package io.github.tki_sor.veilmatics.server;
import java.util.*;
import net.minecraft.core.*;
import org.jspecify.annotations.Nullable;

/// Only joined bed tiles carry stock. A wide charge needs its complete 2x2
/// footprint on every step, including the swept area of a corner.
final class ReheatRoute {
    record Port(BlockPos at,Direction side,int caliber){
        Port(BlockPos at,Direction side){this(at,side,0);}boolean admits(int kind){return caliber==0||caliber==kind;}BlockPos outer(){return at.relative(side);}}
    record Tile(BlockPos seat,int width){
        List<BlockPos> cells(){return width==1?List.of(seat):List.of(seat,seat.east(),seat.south(),seat.east().south());}
    }
    record Path(Tile entry,List<Tile> way,Port exit,Map<Tile,List<Port>> firing){}
    record Shape(BlockPos core,Port charge,List<Path> thin,List<Path> broad,Set<BlockPos> floors){
        @Nullable Path shaft(){return thin.isEmpty()?null:thin.getFirst();}@Nullable Path ring(){return broad.isEmpty()?null:broad.getFirst();}
        List<Path> routes(int kind){return kind==2?broad:thin;}
    }
    static boolean role(VoxelPlant.Snapshot v,BlockPos p,String k){var q=v.parts().get(p);return q!=null&&q.role().equals(k);}
    @Nullable static Shape read(VoxelPlant.Snapshot v){
        var o=v.core();if(o==null||!role(v,o,"hearth_charger"))return null;
        var intake=new Port(o,v.parts().get(o).state().getValue(ReheatParts.Port.FACING));
        var lifts=new HashSet<BlockPos>();var beds=new HashSet<BlockPos>();var hood=new HashSet<BlockPos>();var heat=new ArrayList<Port>();var exits=new ArrayList<Port>();
        for(var q:v.parts().values()){
            var p=q.pos();
            switch(q.role()){
                case "walking_hearth"->beds.add(p);
                case "hearth_lift"->{beds.add(p);lifts.add(p);}
                case "soak_arch"->hood.add(p.below());
                case "hearth_firebox","hearth_exit"->{var d=q.state().getValue(ReheatParts.Port.FACING);if(q.exposed(d))(q.role().equals("hearth_exit")?exits:heat).add(new Port(p,d,q.state().getValueOrElse(ReheatParts.Discharge.GAUGE,0)));}
            }
        }
        exits.sort(Comparator.comparingLong(x->x.at.asLong()));heat.sort(Comparator.comparingLong(x->x.at.asLong()));
        var first=o.relative(intake.side.getOpposite());if(!beds.contains(first)||!v.parts().get(o).exposed(intake.side)||beds.size()<2||exits.isEmpty())return null;
        var shafts=paths(1,first,beds,lifts,hood,heat,exits);var rings=paths(2,first,beds,lifts,hood,heat,exits);
        return shafts.isEmpty()&&rings.isEmpty()?null:new Shape(o,intake,shafts,rings,Set.copyOf(beds));
    }
    private record Visit(Tile t,boolean hot){}
    private static final Direction[] DIRECTIONS={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST,Direction.UP,Direction.DOWN};
    private record Reach(Visit state,int price,int sequence){}
    private static List<Path> paths(int w,BlockPos start,Set<BlockPos> beds,Set<BlockPos> lifts,Set<BlockPos> hood,List<Port> fires,List<Port> exits){
        var tiles=new LinkedHashMap<BlockPos,Tile>();var burners=new HashMap<Tile,List<Port>>();
        for(var p:beds.stream().sorted(Comparator.comparingLong(BlockPos::asLong)).toList()){var t=new Tile(p,w);var cells=t.cells();if(!beds.containsAll(cells))continue;tiles.put(p,t);
            if(!hood.containsAll(cells))continue;
            List<Port> adjacent=fires.stream().filter(f->cells.contains(f.at.relative(f.side.getOpposite()))||cells.contains(f.at.above())).toList();
            if(!adjacent.isEmpty())burners.put(t,adjacent);
        }
        var ports=exits.stream().filter(e->e.admits(w)).toList();if(ports.isEmpty()||burners.isEmpty())return List.of();
        var ends=new HashMap<Tile,List<Port>>();
        for(var e:ports){var inside=e.at.relative(e.side.getOpposite());for(int x=0;x<w;x++)for(int z=0;z<w;z++){
            var t=tiles.get(inside.offset(-x,0,-z));if(t!=null)ends.computeIfAbsent(t,k->new ArrayList<>()).add(e);
        }}
        // One search per stock size on structure change, not a new search per
        // workpiece or per tick. Climbing has the same price here as at the drive.
        var q=new PriorityQueue<Reach>(Comparator.comparingInt(Reach::price).thenComparingInt(Reach::sequence));
        var parent=new HashMap<Visit,Visit>();var prices=new HashMap<Visit,Integer>();int seq=0;
        for(var t:tiles.values())if(t.cells().contains(start)){var seed=new Visit(t,burners.containsKey(t));parent.put(seed,seed);prices.put(seed,0);q.add(new Reach(seed,0,seq++));}
        var found=new LinkedHashMap<Port,Path>();var firesByTile=Map.copyOf(burners);
        while(!q.isEmpty()){
            var next=q.remove();var at=next.state;if(next.price!=prices.get(at))continue;
            if(at.hot&&ends.containsKey(at.t)&&!parent.get(at).equals(at)){
                List<Tile> way=null;
                for(var outlet:ends.get(at.t))if(!found.containsKey(outlet)){
                    if(way==null){var trail=new ArrayList<Tile>();for(var v=at;;v=parent.get(v)){trail.add(v.t);if(parent.get(v).equals(v))break;}
                        Collections.reverse(trail);way=List.copyOf(trail);}
                    found.put(outlet,new Path(way.getFirst(),way,outlet,firesByTile));
                }
                if(found.size()==ports.size())break;
            }
            for(var d:DIRECTIONS){
                var t=tiles.get(at.t.seat.relative(d));if(t==null)continue;
                if(d.getAxis().isVertical()&&(!lifts.containsAll(at.t.cells())||!lifts.containsAll(t.cells())))continue;
                var n=new Visit(t,at.hot||burners.containsKey(t));int cost=next.price+WalkingHearth.workBetween(w,at.t.seat,t.seat);
                if(cost>=prices.getOrDefault(n,Integer.MAX_VALUE))continue;
                prices.put(n,cost);parent.put(n,at);q.add(new Reach(n,cost,seq++));
            }
        }
        return List.copyOf(found.values());
    }
}
