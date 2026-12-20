package io.github.tki_sor.veilmatics.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/// Read-only local topology. Pipes are evaluated from the installed part and
/// its facing. Placement in the same machine, by itself, cannot feed a bath.
public final class EtchManifoldRoutes {
    public enum Kind { SUPPLY, DRAIN, IDLE, MIXED }
    public record Tap(BlockPos duct,BlockPos bath,Direction towardBath){}
    public record Terminal(BlockPos position,Direction outside){}
    public record Hop(BlockPos section,Direction inlet,Direction outlet){}

    public static final class Circuit {
        private final Kind kind;
        private final List<BlockPos> sections;
        private final List<Tap> taps;
        private final List<Terminal> ports;
        private final Map<BlockPos,List<BlockPos>> edges;
        private record Head(BlockPos stem,int ceiling){}
        private final LinkedHashMap<Head,Map<BlockPos,BlockPos>> trees=new LinkedHashMap<>(8,.75f,true);
        Circuit(Kind kind,List<BlockPos> sections,List<Tap> taps,List<Terminal> ports,Map<BlockPos,List<BlockPos>> edges){
            this.kind=kind;this.sections=List.copyOf(sections);this.taps=List.copyOf(taps);
            this.ports=List.copyOf(ports);this.edges=Map.copyOf(edges);
        }
        public Kind kind(){return kind;}
        public List<BlockPos> sections(){return sections;}
        public List<Tap> taps(){return taps;}
        public List<Terminal> ports(){return ports;}

        private Map<BlockPos,BlockPos> tree(BlockPos origin,int ceiling){
            var key=new Head(origin,ceiling);var cached=trees.get(key);if(cached!=null)return cached;
            if(origin.getY()>ceiling||!edges.containsKey(origin))return Map.of();
            if(trees.size()>=8)trees.pollFirstEntry();
            var found=new HashMap<BlockPos,BlockPos>();var queue=new ArrayDeque<BlockPos>();
            found.put(origin,origin);queue.add(origin);
            while(!queue.isEmpty()){
                var p=queue.removeFirst();
                for(var q:edges.getOrDefault(p,List.of()))if(q.getY()<=ceiling&&found.putIfAbsent(q,p)==null)queue.addLast(q);
            }
            var baked=Map.copyOf(found);trees.put(key,baked);return baked;
        }

        private List<Hop> trace(BlockPos port,BlockPos bath){
            var endpoint=ports.stream().filter(p->p.position().equals(port)).findFirst().orElse(null);
            if(endpoint==null||kind!=Kind.SUPPLY&&kind!=Kind.DRAIN)return List.of();
            // These are passive, visibly plumbed internals. A real pressure
            // source can be installed at a higher inlet; an unpowered header
            // cannot secretly lift fresh water or send a gravity drain uphill.
            int ceiling=kind==Kind.SUPPLY?port.getY():bath.getY()-1;
            if(kind==Kind.SUPPLY&&bath.getY()>ceiling||port.getY()>ceiling)return List.of();
            var stem=port.relative(endpoint.outside().getOpposite());var trail=tree(stem,ceiling);
            // The route runs from the outlet to the chosen real bath tap. Never
            // light an unrelated branch merely because it shares the header.
            List<BlockPos> chosen=List.of();
            for(var tap:taps)if(tap.bath().equals(bath)&&trail.containsKey(tap.duct())){
                var path=new ArrayList<BlockPos>();var at=tap.duct();
                do{path.add(at);var preceding=trail.get(at);if(at.equals(stem))break;at=preceding;}while(at!=null);
                if(chosen.isEmpty()||path.size()<chosen.size())chosen=path.reversed();
            }
            if(chosen.isEmpty())return List.of();
            var hops=new ArrayList<Hop>();
            for(int i=0;i<chosen.size();i++){
                var here=chosen.get(i);
                var last=i>0?chosen.get(i-1):port;var next=i+1<chosen.size()?chosen.get(i+1):bath;
                var inlet=step(here,last);var outlet=step(here,next);
                if(inlet==null||outlet==null)return List.of();
                hops.add(kind==Kind.SUPPLY?new Hop(here,inlet,outlet):new Hop(here,outlet,inlet));
            }
            return kind==Kind.SUPPLY?List.copyOf(hops):List.copyOf(hops.reversed());
        }

        private static @Nullable Direction step(BlockPos p,BlockPos q){
            for(var side:Direction.values())if(p.relative(side).equals(q))return side;
            return null;
        }
    }
    public record Plan(Map<BlockPos,Circuit> ducts,Map<BlockPos,Circuit> supplyPorts,
                       Map<BlockPos,Circuit> recoveryPorts,Map<BlockPos,List<Circuit>> bathSupplies,
                       Map<BlockPos,List<Circuit>> bathReturns){
        public static final Plan NONE=new Plan(Map.of(),Map.of(),Map.of(),Map.of(),Map.of());
        /// Pure once-per-structure mapping for an actual connected fresh-water inlet.
        public List<EtchBathPlan.Basin> suppliedBasins(BlockPos core,BlockPos inlet,EtchBathLayout vessels){
            var route=supplyPorts.get(inlet);if(route==null)return List.of();
            return route.taps().stream().filter(t->!route.trace(inlet,t.bath()).isEmpty()).map(t->vessels.basins().index().get(cell(core,t.bath())))
                    .filter(java.util.Objects::nonNull).distinct().toList();
        }
        public List<Terminal> returnTraps(BlockPos meteredBath){
            return bathReturns.getOrDefault(meteredBath,List.of()).stream().flatMap(c->c.ports().stream()).distinct().toList();
        }
        public List<Hop> freshTrace(BlockPos port,BlockPos tapBath){
            var c=supplyPorts.get(port);return c==null?List.of():c.trace(port,tapBath);
        }
        public List<Hop> rinseTrace(BlockPos fromBath,BlockPos receivingTrap){
            var c=recoveryPorts.get(receivingTrap);return c==null?List.of():c.trace(receivingTrap,fromBath);
        }
        public int usableTaps(Circuit route){
            return (int)route.taps().stream().filter(t->route.ports().stream()
                    .anyMatch(p->!route.trace(p.position(),t.bath()).isEmpty())).count();
        }
        public boolean connectedSupply(BlockPos port,BlockPos bath){return !freshTrace(port,bath).isEmpty();}
        public boolean connectedReturn(BlockPos bath,BlockPos drain){return !rinseTrace(bath,drain).isEmpty();}
    }
    private static final Comparator<BlockPos> ORDER=Comparator.comparingLong(BlockPos::asLong);

    private record Cached(java.lang.ref.WeakReference<VoxelPlant.Snapshot> shape,Plan plan){}
    private static final ThreadLocal<Cached> LAST=new ThreadLocal<>();

    public static Plan read(VoxelPlant.Snapshot structure){
        if(!structure.formed())return Plan.NONE;
        var old=LAST.get();
        if(old!=null&&old.shape.get()==structure)return old.plan;
        var plan=build(structure);
        LAST.set(new Cached(new java.lang.ref.WeakReference<>(structure),plan));
        return plan;
    }

    private static Plan build(VoxelPlant.Snapshot structure) {
        if(!structure.formed())return Plan.NONE;
        var all=structure.parts();
        var pending=new LinkedHashSet<BlockPos>();
        all.values().stream().filter(p->p.state().getBlock() instanceof EtchManifoldBlock)
                .map(VoxelPlant.Part::pos).sorted(ORDER).forEach(pending::add);
        if(pending.isEmpty())return Plan.NONE;

        var byDuct=new HashMap<BlockPos,Circuit>();
        var sources=new HashMap<BlockPos,Circuit>();
        var drains=new HashMap<BlockPos,Circuit>();
        var supply=new HashMap<BlockPos,List<Circuit>>();
        var returns=new HashMap<BlockPos,List<Circuit>>();
        while(!pending.isEmpty()){
            var queue=new ArrayDeque<BlockPos>();queue.add(pending.removeFirst());
            var sections=new ArrayList<BlockPos>();
            var edges=new HashMap<BlockPos,List<BlockPos>>();
            var intake=new LinkedHashSet<Terminal>();var draw=new LinkedHashSet<Terminal>();
            var bath=new LinkedHashSet<Tap>();
            while(!queue.isEmpty()){
                var here=queue.remove();sections.add(here);
                var node=all.get(here);var connected=new ArrayList<BlockPos>(6);
                for(var to:Direction.values()){
                    if(node.exposed(to)||!EtchManifoldBlock.open(node.state(),to))continue;
                    var other=all.get(here.relative(to));
                    if(other==null||other.exposed(to.getOpposite())||!EtchManifoldBlock.mayJoin(other.state(),to))continue;
                    if(other.state().getBlock() instanceof EtchManifoldBlock){
                        connected.add(other.pos());
                        if(pending.remove(other.pos()))queue.add(other.pos());continue;
                    }
                    if(other.state().getBlock() instanceof EtchingPart.Bath){
                        bath.add(new Tap(here,other.pos(),to));continue;
                    }
                    if(!EtchingPart.reaches(other))continue;
                    var fitting=new Terminal(other.pos(),other.state().getValue(EtchingPart.Port.FACING));
                    if(other.role().equals(EtchingPart.WATER))intake.add(fitting);
                    else if(other.state().getBlock() instanceof EtchingPart.Settler)draw.add(fitting);
                }
                edges.put(here,List.copyOf(connected));
            }
            Kind kind=!intake.isEmpty()&&!draw.isEmpty()?Kind.MIXED:
                    !intake.isEmpty()?Kind.SUPPLY:!draw.isEmpty()?Kind.DRAIN:Kind.IDLE;

            // Gravity return may leave the bottom of a paid wet bed. A pipe
            // touching its top is not an unpowered siphon or an extra drain.
            var usable=bath.stream().filter(t->kind==Kind.SUPPLY||kind==Kind.DRAIN&&t.towardBath()==Direction.UP)
                    .sorted(Comparator.comparing(Tap::bath,ORDER).thenComparing(Tap::duct,ORDER)).toList();
            var terminals=new ArrayList<Terminal>(intake);terminals.addAll(draw);
            terminals.sort(Comparator.comparing(Terminal::position,ORDER));
            sections.sort(ORDER);
            var run=new Circuit(kind,sections,usable,terminals,edges);
            for(var pos:sections)byDuct.put(pos,run);
            if(kind!=Kind.SUPPLY&&kind!=Kind.DRAIN)continue;
            var byPort=kind==Kind.SUPPLY?sources:drains;
            for(var endpoint:terminals)byPort.put(endpoint.position(),run);
            var byBath=kind==Kind.SUPPLY?supply:returns;
            for(var at:usable.stream().map(Tap::bath).distinct().toList())
                byBath.computeIfAbsent(at,ignored->new ArrayList<>()).add(run);
        }
        return new Plan(Map.copyOf(byDuct),Map.copyOf(sources),Map.copyOf(drains),immutable(supply),immutable(returns));
    }
    public static boolean hasInwardManifold(VoxelPlant.Snapshot structure,BlockPos port){
        var part=structure.parts().get(port);
        if(part==null||!part.role().equals(EtchingPart.WATER)||!EtchingPart.reaches(part))return false;
        var inside=part.pos().relative(part.state().getValue(EtchingPart.Port.FACING).getOpposite());
        var next=structure.parts().get(inside);
        return next!=null&&next.state().getBlock() instanceof EtchManifoldBlock;
    }

    public static EtchBathPlan.Cell cell(BlockPos core,BlockPos bath){
        return new EtchBathPlan.Cell(bath.getX()-core.getX(),bath.getY()-core.getY(),bath.getZ()-core.getZ());
    }
    private static Map<BlockPos,List<Circuit>> immutable(Map<BlockPos,List<Circuit>> mutable){
        mutable.replaceAll((k,v)->List.copyOf(v));return Map.copyOf(mutable);
    }
    private EtchManifoldRoutes(){}
}
