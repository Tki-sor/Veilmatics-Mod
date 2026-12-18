package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

record EtchTrackPlan(Map<BlockPos,List<BlockPos>> fromBath,Map<BlockPos,EtchTrackPlan.Feed> intoPress,
                    Map<BlockPos,EtchTrackPlan.Switch> switches,Map<BlockPos,EtchTrackPlan.Route> routes,
                    Map<BlockPos,EtchTrackPlan.Feed> exports){
    static final EtchTrackPlan NONE=new EtchTrackPlan(Map.of(),Map.of(),Map.of(),Map.of(),Map.of());
    record Outlet(BlockPos pos,boolean export){}
    record Route(List<BlockPos> cells,@Nullable Outlet opening,@Nullable Switch end){
        boolean reachable(ServerLevel l){
            if(end==null)return opening!=null;
            var selected=end.active(l);
            return selected!=null&&selected.reachable(l);
        }
    }
    record Switch(BlockPos pos,@Nullable Route main,@Nullable Route branch){
        @Nullable Route active(ServerLevel l){return EtchDiverter.selected(l,pos)?branch:main;}
    }
    record Feed(BlockPos slot,@Nullable Switch selector,boolean switched){
        boolean active(ServerLevel l){return selector==null||EtchDiverter.selected(l,selector.pos)==switched;}
    }
    record Claims(Set<BlockPos> tracks,Set<BlockPos> outlets){
        Claims(){this(new HashSet<>(),new HashSet<>());}
    }

    /// Follow every actually placed entrance and exit, then attach the real wet
    /// station's physical cells to its reachable real presses. Each role has
    /// one entrance, so a cycle or two branches claiming one press never fan out.
    static EtchTrackPlan read(VoxelPlant.Snapshot s,List<EtchingGallery.Station> stations){
        if(s.count(EtchLinkBlock.ROLE)+s.count(EtchDiverter.ROLE)==0)return NONE;
        var dry=new HashSet<BlockPos>();
        var directed=new LinkedHashMap<BlockPos,List<BlockPos>>();
        var inverse=new LinkedHashMap<BlockPos,Feed>();
        var switches=new LinkedHashMap<BlockPos,Switch>();
        var routes=new LinkedHashMap<BlockPos,Route>();
        var exports=new LinkedHashMap<BlockPos,Feed>();
        var claimed=new Claims();
        for(var station:stations)if(station.press())dry.add(station.bench());
        for(var station:stations){
            if(station.press())continue;
            var vat=station.bench();var part=s.parts().get(vat);
            for(var f:Direction.values()){
                if(part.exposed(f))continue;
                var route=trace(s,dry,claimed,new HashSet<>(),vat.relative(f),f.getOpposite(),false);
                if(route==null)continue;
                routes.put(vat,route);directed.put(vat,route.cells);
                bind(inverse,exports,switches,route,null,false);
                break;
            }
        }
        return new EtchTrackPlan(Map.copyOf(directed),Map.copyOf(inverse),Map.copyOf(switches),Map.copyOf(routes),Map.copyOf(exports));
    }

    private static @Nullable Route trace(VoxelPlant.Snapshot s,Set<BlockPos> dry,Claims taken,Set<BlockPos> seen,
                                         BlockPos at,Direction enter,boolean allowDirect){
        var cells=new ArrayList<BlockPos>();
        while(!taken.tracks.contains(at)){
            var part=s.parts().get(at);
            if(part==null||part.exposed(enter))break;
            var state=part.state();
            boolean external=part.role().equals(EtchingPart.CRYSTAL)&&EtchingPart.reaches(part)
                    &&state.getValue(EtchingPart.Port.FACING)==enter.getOpposite();
            if(dry.contains(at)||external){
                if((!allowDirect&&cells.isEmpty())||!taken.outlets.add(at))return null;
                taken.tracks.addAll(cells);
                return new Route(List.copyOf(cells),new Outlet(at,external),null);
            }
            if(EtchLinkBlock.input(state)!=enter||!seen.add(at))break;
            if(state.getBlock() instanceof EtchDiverter){
                var fork=state.getValue(EtchDiverter.FORK);
                var main=follow(s,dry,taken,seen,part,fork.main);
                var branch=follow(s,dry,taken,seen,part,fork.branch);
                if(main==null&&branch==null)return null;
                cells.add(at);taken.tracks.addAll(cells);
                return new Route(List.copyOf(cells),null,new Switch(at,main,branch));
            }
            var go=state.getValue(EtchLinkBlock.FACING);
            if(go==enter||part.exposed(go))break;
            cells.add(at);at=at.relative(go);enter=go.getOpposite();
        }
        return null;
    }

    private static @Nullable Route follow(VoxelPlant.Snapshot s,Set<BlockPos> dry,Claims taken,
                                          Set<BlockPos> seen,VoxelPlant.Part fork,Direction out){
        return fork.exposed(out)?null:trace(s,dry,taken,seen,fork.pos().relative(out),out.getOpposite(),true);
    }

    private static void bind(Map<BlockPos,Feed> inverse,Map<BlockPos,Feed> exports,Map<BlockPos,Switch> switches,
                             Route r,@Nullable Switch parent,boolean branch){
        if(r.end!=null){
            var fork=r.end;
            switches.put(fork.pos,fork);
            if(fork.main!=null)bind(inverse,exports,switches,fork.main,fork,false);
            if(fork.branch!=null)bind(inverse,exports,switches,fork.branch,fork,true);
        }else if(r.opening!=null){
            var feed=r.cells.isEmpty()
                    ?parent==null?null:new Feed(parent.pos,parent,branch)
                    :new Feed(r.cells.getLast(),null,false);
            if(feed!=null)(r.opening.export?exports:inverse).put(r.opening.pos,feed);
        }
    }

    @Nullable EtchLinkStore exportAt(ServerLevel l,BlockPos gate){
        var feed=exports.get(gate);
        var found=feed!=null&&feed.active(l)?tile(l,feed.slot):null;
        return found!=null&&found.settled(l.getGameTime())?found:null;
    }

    @Nullable EtchLinkStore local(ServerLevel l,EtchingGallery.Station station){
        if(station.press()){
            var feed=intoPress.get(station.bench());
            var found=feed!=null&&feed.active(l)?tile(l,feed.slot):null;
            return found!=null&&found.settled(l.getGameTime())?found:null;
        }
        var route=routes.get(station.bench());
        return route!=null&&route.reachable(l)?tile(l,route.cells.getFirst()):null;
    }

    private static @Nullable EtchLinkStore tile(ServerLevel l,BlockPos p){
        if(!(TransportBlockEntity.present(l,p) instanceof EtchLinkStore slot))return null;
        return slot.getBlockState().getBlock() instanceof EtchDiverter||!SignalLanes.held(l,p)?slot:null;
    }
    private static boolean shift(ServerLevel l,BlockPos from,BlockPos to){
        var a=tile(l,from);var b=tile(l,to);
        if(a==null||!a.settled(l.getGameTime())||b==null||b.getAmountAsLong(0)!=0)return false;
        var resource=a.getResource(0);
        try(var tx=Transaction.openRoot()){
            if(b.insert(0,resource,1,tx)!=1||a.extract(0,resource,1,tx)!=1)return false;
            tx.commit();return true;
        }
    }

    /// Drain deeper limbs before sending a new piece. Once through a fork,
    /// the crystal belongs to that physical branch, even if the signal changes.
    private static boolean advance(ServerLevel l,Route route){
        boolean moved=false;
        if(route.end!=null){
            var fork=route.end;
            var alternate=EtchDiverter.selected(l,fork.pos);
            EtchDiverter.show(l,fork.pos,alternate);
            if(fork.main!=null)moved|=advance(l,fork.main);
            if(fork.branch!=null)moved|=advance(l,fork.branch);
            var selected=alternate?fork.branch:fork.main;
            if(selected!=null&&!selected.cells.isEmpty())moved|=shift(l,fork.pos,selected.cells.getFirst());
        }
        var cells=route.cells;
        for(int i=cells.size()-2;i>=0;i--)moved|=shift(l,cells.get(i),cells.get(i+1));
        return moved;
    }

    boolean advance(ServerLevel l){
        boolean moved=false;
        for(var route:routes.values())moved|=advance(l,route);
        return moved;
    }
}
