package io.github.tki_sor.veilmatics.server;

import java.util.Comparator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/// The default is one carrier per rail component. A marked dispatch desk
/// can allocate the real routes within that component without sharing cells.
record PavilionDispatch(Map<BlockPos,List<BlockPos>> work,Map<BlockPos,BlockPos> owners,
                        Set<BlockPos> sharing,List<BlockPos> intakes,boolean sectioned,
                        Map<BlockPos,BlockPos> sections) {
    static final PavilionDispatch EMPTY=new PavilionDispatch(Map.of(),Map.of(),Set.of(),List.of(),false,Map.of());
    static PavilionDispatch survey(VoxelPlant.Snapshot body){
        var all=body.parts().values().stream().filter(p->PavilionBlock.isSupply(p.role()))
                .sorted(Comparator.<VoxelPlant.Part>comparingInt(p->p.pos().equals(body.core())?0:1)
                        .thenComparingLong(p->p.pos().asLong())).toList();
        if(all.stream().anyMatch(p->p.exposed(p.state().getValue(PavilionBlock.Head.FACING))
                &&p.state().getValue(PavilionBlock.Head.SECTIONED)))return sectioned(body,all);
        var work=new LinkedHashMap<BlockPos,List<BlockPos>>();
        var seats=new LinkedHashMap<BlockPos,BlockPos>();
        var shared=new HashSet<BlockPos>();
        var taken=new HashSet<BlockPos>();
        for(var port:all){
            if(!port.exposed(port.state().getValue(PavilionBlock.Head.FACING)))continue;
            var route=PavilionRail.from(body,port.pos());
            var rails=route.previous().keySet().stream()
                    .filter(p->body.parts().get(p).role().equals(PavilionBlock.RAIL)).toList();
            if(rails.stream().anyMatch(taken::contains)){
                shared.add(port.pos());
                continue;
            }
            var targets=route.bays().stream().filter(p->!seats.containsKey(p)).toList();
            if(targets.isEmpty())continue;
            taken.addAll(rails);
            targets.forEach(p->seats.put(p,port.pos()));
            work.put(port.pos(),targets);
        }
        return new PavilionDispatch(Map.copyOf(work),Map.copyOf(seats),Set.copyOf(shared),
                all.stream().map(VoxelPlant.Part::pos).toList(),false,Map.of());
    }
    private record Trail(BlockPos from,BlockPos to,List<BlockPos> cells){}
    private static PavilionDispatch sectioned(VoxelPlant.Snapshot body,List<VoxelPlant.Part> all){
        var paths=new ArrayList<Trail>();
        var usable=new HashSet<BlockPos>();
        for(var intake:all){
            if(!intake.exposed(intake.state().getValue(PavilionBlock.Head.FACING)))continue;
            var rail=PavilionRail.from(body,intake.pos());
            if(!rail.bays().isEmpty())usable.add(intake.pos());
            for(var terminal:rail.bays())paths.add(new Trail(intake.pos(),terminal,rail.path(intake.pos(),terminal)));
        }
        paths.sort(Comparator.<Trail>comparingInt(p->p.cells.size()).thenComparingLong(p->p.from.asLong())
                .thenComparingLong(p->p.to.asLong()));
        var owned=new LinkedHashMap<BlockPos,BlockPos>();
        var bays=new LinkedHashMap<BlockPos,BlockPos>();
        var assigned=new LinkedHashMap<BlockPos,List<BlockPos>>();
        // Give each viable desk a local assignment first, then allocate extra
        // benches where their route does not occupy another desk's track.
        for(boolean first:new boolean[]{true,false})for(var trail:paths){
            if(bays.containsKey(trail.to)||first&&assigned.containsKey(trail.from))continue;
            var cells=trail.cells;
            if(cells.stream().anyMatch(p->owned.containsKey(p)&&!owned.get(p).equals(trail.from))){
                // An original shortest route is busy. Accept a real bypass
                // only if every installed cell it needs remains disjoint.
                cells=PavilionRail.from(body,trail.from,p->!owned.containsKey(p)||owned.get(p).equals(trail.from))
                        .path(trail.from,trail.to);
                if(cells.isEmpty())continue;
            }
            for(var f:cells)owned.put(f,trail.from);
            bays.put(trail.to,trail.from);
            assigned.computeIfAbsent(trail.from,unused->new ArrayList<>()).add(trail.to);
        }
        usable.removeAll(assigned.keySet());
        assigned.replaceAll((p,stops)->List.copyOf(stops));
        return new PavilionDispatch(Map.copyOf(assigned),Map.copyOf(bays),Set.copyOf(usable),
                all.stream().map(VoxelPlant.Part::pos).toList(),true,Map.copyOf(owned));
    }

    /// Normal travel uses only this desk's real and disjoint rail cells.
    /// A recalled, already loaded car may also use formerly allocated free
    /// track, but never take a live section that belongs to another desk.
    boolean mayEnter(BlockPos desk,BlockPos next,boolean returningFromCut){
        if(!sectioned)return true;
        var owner=sections.get(next);
        return desk.equals(owner)||desk.equals(next)||returningFromCut&&owner==null;
    }

    static PavilionDispatch active(ServerLevel l,VoxelPlant.Snapshot body){
        if(!body.formed()||body.core()==null)return EMPTY;
        return TransportBlockEntity.present(l,body.core()) instanceof PavilionSupply core?core.dispatch(body):EMPTY;
    }
    List<BlockPos> bays(BlockPos supply){return work.getOrDefault(supply,List.of());}
}
