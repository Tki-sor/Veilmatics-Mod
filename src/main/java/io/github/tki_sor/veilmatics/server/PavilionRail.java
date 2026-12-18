package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.PavilionBlock.BAY;
import static io.github.tki_sor.veilmatics.server.PavilionBlock.isSupply;
import static io.github.tki_sor.veilmatics.server.PavilionBlock.RAIL;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/// Six-direction physical routing. Unrelated structural cells cannot carry a
/// sample; an analyzer is always a terminal and never another cell's route.
record PavilionRail(List<BlockPos> bays,Map<BlockPos,BlockPos> previous) {
    static PavilionRail from(VoxelPlant.Snapshot s,@Nullable BlockPos at){
        return from(s,at,unused->true);
    }
    static PavilionRail from(VoxelPlant.Snapshot s,@Nullable BlockPos at,
                             java.util.function.Predicate<BlockPos> allowed){
        if(at==null||!s.parts().containsKey(at))return new PavilionRail(List.of(),Map.of());
        var todo=new ArrayDeque<BlockPos>();
        var before=new HashMap<BlockPos,BlockPos>();
        var ends=new ArrayList<BlockPos>();
        todo.add(at);before.put(at,at);
        while(!todo.isEmpty()){
            var p=todo.removeFirst();var part=s.parts().get(p);
            if(part.role().equals(BAY)){
                ends.add(p);
                if(!p.equals(at))continue;
            }
            if(isSupply(part.role())&&!p.equals(at))continue;
            for(var d:Direction.values()){
                if(part.exposed(d))continue;
                var next=p.relative(d);var neighbor=s.parts().get(next);
                if(neighbor==null||before.containsKey(next)||!allowed.test(next)||neighbor.exposed(d.getOpposite()))continue;
                if(!neighbor.role().equals(RAIL)&&(isSupply(part.role())||part.role().equals(BAY)))continue;
                if(!(neighbor.role().equals(RAIL)||neighbor.role().equals(BAY)||isSupply(neighbor.role())))continue;
                before.put(next,p);todo.addLast(next);
            }
        }
        return new PavilionRail(List.copyOf(ends),Map.copyOf(before));
    }

    /// The survey only allocates real covered cells, not the whole component.
    List<BlockPos> path(BlockPos start,BlockPos dest){
        if(!previous.containsKey(dest))return List.of();
        var ordered=new ArrayList<BlockPos>();
        for(var pos=dest;;pos=previous.get(pos)){
            ordered.add(pos);
            if(pos.equals(start))break;
        }
        return ordered.reversed();
    }

    @Nullable BlockPos step(BlockPos start,BlockPos target){
        if(!previous.containsKey(target)||target.equals(start))return null;
        var parent=previous.get(target);
        while(!parent.equals(start)){target=parent;parent=previous.get(target);}
        return target;
    }

    static boolean connected(ServerLevel l,BlockPos p){
        var snapshot=VoxelPlant.read(l,p);
        return PavilionDispatch.active(l,snapshot).owners().containsKey(p);
    }
}
