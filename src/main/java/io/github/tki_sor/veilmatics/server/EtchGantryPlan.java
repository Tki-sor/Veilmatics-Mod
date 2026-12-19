package io.github.tki_sor.veilmatics.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// The placed rail is a graph, not the outside dimensions of the machine.
/// An unsupported limb is usable only within six actual rail steps of a mount.
public final class EtchGantryPlan {
    public static final String GUIDE="etch_gantry_rail";
    private static final int UNSUPPORTED_STEPS=6;
    static final int CARRIAGE_SPAN_J=80, CARRIAGE_VERTICAL_J=140;
    private static final Comparator<BlockPos> ORDER=Comparator.comparingLong(BlockPos::asLong);
    private final Set<BlockPos> installed;
    private final Map<BlockPos,List<BlockPos>> connected;
    private final Map<BlockPos,Route> routes;
    private final Set<BlockPos> intakes;
    private final Map<BlockPos,Set<BlockPos>> exits;

    private EtchGantryPlan(Set<BlockPos> installed,Map<BlockPos,List<BlockPos>> connected,Map<BlockPos,Route> routes,
                           Set<BlockPos> intakes,Map<BlockPos,Set<BlockPos>> exits){
        this.installed=installed;
        this.connected=connected;
        this.routes=routes;this.intakes=intakes;this.exits=exits;
    }

    public record Route(BlockPos intake,BlockPos bath,BlockPos output,List<BlockPos> inward,List<BlockPos> outward,long signature,
                        Set<BlockPos> footprint){
        public Route{
            intake=intake.immutable();bath=bath.immutable();output=output.immutable();
            inward=List.copyOf(inward);outward=List.copyOf(outward);footprint=Set.copyOf(footprint);
        }
        public Route(BlockPos intake,BlockPos bath,BlockPos output,List<BlockPos> inward,List<BlockPos> outward,long signature){
            this(intake,bath,output,inward,outward,signature,union(inward,outward));
        }
        private static Set<BlockPos> union(List<BlockPos> inward,List<BlockPos> outward){
            var all=new java.util.HashSet<BlockPos>(inward);all.addAll(outward);return Set.copyOf(all);
        }
        /// Six real vertical excursions serve three different physical sites:
        /// pickup, wet treatment and unload. Both actual tracks are traversed
        /// twice; the empty clamp does not teleport back to the intake.
        public int motionJ(){return 6*CARRIAGE_VERTICAL_J+2*(travelJ(inward)+travelJ(outward));}
        private static int travelJ(List<BlockPos> route){
            int work=0;
            for(int i=1;i<route.size();i++)work+=route.get(i-1).getY()==route.get(i).getY()
                    ?CARRIAGE_SPAN_J:CARRIAGE_VERTICAL_J;
            return work;
        }
        public boolean shares(Route other){
            return intake.equals(other.intake)||output.equals(other.output)
                    ||footprint.stream().anyMatch(other.footprint::contains);
        }
    }

    public boolean hasRails(){return !installed.isEmpty();}
    public Set<BlockPos> installed(){return installed;}
    public Map<BlockPos,List<BlockPos>> connected(){return connected;}
    public Map<BlockPos,Route> routes(){return routes;}
    boolean stillOpen(Route past){
        if(!intakes.contains(past.intake)||!exits.getOrDefault(past.bath,Set.of()).contains(past.output))return false;
        return crosses(past.inward,past.intake.above(),past.bath.above())
                &&crosses(past.outward,past.bath.above(),past.output.above());
    }
    private boolean crosses(List<BlockPos> path,BlockPos first,BlockPos last){
        if(path.isEmpty()||!first.equals(path.getFirst())||!last.equals(path.getLast())||!connected.containsKey(first))return false;
        for(int n=1;n<path.size();n++)if(!connected.getOrDefault(path.get(n-1),List.of()).contains(path.get(n)))return false;
        return true;
    }

    static EtchGantryPlan read(VoxelPlant.Snapshot shape,List<EtchingGallery.Station> stations,EtchTrackPlan transport,
                                List<VoxelPlant.Part> feed,List<VoxelPlant.Part> exports){
        var installed=shape.parts().values().stream().filter(p->GUIDE.equals(p.role()))
                .map(VoxelPlant.Part::pos).collect(java.util.stream.Collectors.toUnmodifiableSet());
        if(installed.isEmpty())return new EtchGantryPlan(installed,Map.of(),Map.of(),Set.of(),Map.of());
        var links=supported(shape,installed);
        var found=new LinkedHashMap<BlockPos,Route>();
        var outputByBath=new LinkedHashMap<BlockPos,Set<BlockPos>>();
        var stockDocks=feed.stream().map(VoxelPlant.Part::pos).toList();
        for(var station:stations){
            if(station.press()||!links.containsKey(station.bench().above())||!EtchGantryClearance.liftFits(station.bench()))continue;
            var bath=station.bench();
            var intake=best(bath,stockDocks,links);
            var installedDownstream=transport.fromBath().get(bath);
            var exits=installedDownstream==null?exports.stream().map(VoxelPlant.Part::pos).toList()
                    :List.of(installedDownstream.getFirst());
            outputByBath.put(bath,Set.copyOf(exits));
            var out=best(bath,exits,links);
            if(intake==null||out==null)continue;
            var inbound=List.copyOf(intake.steps.reversed());
            var outbound=out.steps;
            found.put(bath,new Route(intake.port,bath,out.port,inbound,outbound,signature(intake.port,bath,out.port,inbound,outbound)));
        }
        return new EtchGantryPlan(installed,Map.copyOf(links),Map.copyOf(found),Set.copyOf(stockDocks),Map.copyOf(outputByBath));
    }

    private static Map<BlockPos,List<BlockPos>> supported(VoxelPlant.Snapshot shape,Set<BlockPos> installed){
        var support=new ArrayDeque<BlockPos>();
        var distance=new HashMap<BlockPos,Integer>();
        installed.stream().sorted(ORDER).filter(p->isMounted(shape,p)).forEach(p->{support.add(p);distance.put(p,0);});
        while(!support.isEmpty()){
            var here=support.removeFirst();var n=distance.get(here);
            if(n==UNSUPPORTED_STEPS)continue;
            for(var side:Direction.values()){
                var next=here.relative(side);
                if(installed.contains(next)&&distance.putIfAbsent(next,n+1)==null)support.addLast(next);
            }
        }
        var links=new LinkedHashMap<BlockPos,List<BlockPos>>();
        distance.keySet().stream().sorted(ORDER).forEach(p->links.put(p,
                java.util.Arrays.stream(Direction.values()).map(p::relative).filter(distance::containsKey).toList()));
        return Map.copyOf(links);
    }

    /// Identical actual rail geometry for machine formation and construction preview.
    /// An unfinished input/lease is not reported here as production capacity.
    public static int[] guidePreview(VoxelPlant.Snapshot shape){
        var requested=shape.parts().values().stream().filter(p->GUIDE.equals(p.role()))
                .map(VoxelPlant.Part::pos).collect(java.util.stream.Collectors.toUnmodifiableSet());
        return relativeCells(shape.core(),supported(shape,requested));
    }
    static int[] relativeCells(@Nullable BlockPos origin,Map<BlockPos,List<BlockPos>> nodes){
        if(origin==null||nodes.isEmpty())return new int[0];
        var points=nodes.keySet().stream().sorted(ORDER).toList();
        var values=new int[points.size()*4];int i=0;
        for(var p:points){
            values[i++]=p.getX()-origin.getX();values[i++]=p.getY()-origin.getY();values[i++]=p.getZ()-origin.getZ();
            int mask=0;
            for(var face:Direction.values())if(nodes.get(p).contains(p.relative(face)))mask|=1<<face.get3DDataValue();
            values[i++]=mask;
        }
        return values;
    }

    private static boolean isMounted(VoxelPlant.Snapshot shape,BlockPos rail){
        // Bare guides cannot mutually support an unbounded flight across a yard.
        // Share a real frame, bracket station, or side column at an occupied spot.
        for(var side:Direction.values()){
            var p=shape.parts().get(rail.relative(side));
            if(p!=null&&(p.state().getBlock() instanceof MillGantryFrame
                    ||(side==Direction.DOWN&&(p.role().equals(EtchingPart.BATH)||p.role().equals(EtchingPart.STOCK)
                    ||p.role().equals(EtchingPart.CRYSTAL)||p.role().equals(EtchLinkBlock.ROLE)||p.role().equals(EtchDiverter.ROLE)))))return true;
        }
        return false;
    }

    private record Reach(BlockPos port,List<BlockPos> steps){}
    private static @Nullable Reach best(BlockPos bath,List<BlockPos> ports,Map<BlockPos,List<BlockPos>> links){
        if(ports.isEmpty())return null;
        var start=bath.above();
        var accepted=new HashMap<BlockPos,BlockPos>();
        for(var port:ports)if(links.containsKey(port.above()))accepted.putIfAbsent(port.above(),port);
        if(accepted.isEmpty())return null;
        var q=new ArrayDeque<BlockPos>();q.add(start);
        var prior=new HashMap<BlockPos,BlockPos>();prior.put(start,start);
        while(!q.isEmpty()){
            var end=q.removeFirst();var port=accepted.get(end);
            if(port!=null){
                var path=new ArrayList<BlockPos>();
                for(var p=end;!p.equals(start);p=prior.get(p))path.add(p);
                path.add(start);Collections.reverse(path);
                return new Reach(port,List.copyOf(path));
            }
            for(var next:links.getOrDefault(end,List.of())){
                if(prior.putIfAbsent(next,end)==null)q.addLast(next);
            }
        }
        return null;
    }

    private static long signature(BlockPos stock,BlockPos bath,BlockPos sink,List<BlockPos> in,List<BlockPos> out){
        long h=0xcbf29ce484222325L;
        for(var p:List.of(stock,bath,sink))h=mix(h,p.asLong());
        h=mix(h,in.size());for(var p:in)h=mix(h,p.asLong());
        h=mix(h,out.size());for(var p:out)h=mix(h,p.asLong());
        return h;
    }
    private static long mix(long h,long data){return (h^data)*0x100000001b3L;}
    /// Each wire-quantized target belongs either to the rail cell itself or
    /// to the intake, bath or outlet immediately below that rail.
    public static boolean atRailSeat(Vec3 point){
        return Math.abs(point.y-Math.floor(point.y)-.11)<.025;
    }
    public static BlockPos supportAt(Vec3 point){
        var cell=BlockPos.containing(point);
        return atRailSeat(point)?cell:cell.above();
    }
    public static Vec3 railCenter(BlockPos rail){return new Vec3(rail.getX()+.5,rail.getY()+.11,rail.getZ()+.5);}
    public static Vec3 dipPoint(BlockPos bath){return new Vec3(bath.getX()+.5,bath.getY()+.37,bath.getZ()+.5);}
}
