package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;

/// Lace a single cable along the player's actual upper beams, not along a
/// straight line through a missing corner. A branch that carries no sheave
/// never gets cable. Cells shared on the way between two returns are retraced.
final class ForgeRope {
    static int[] course(Set<BlockPos> beams,BlockPos drum,Collection<BlockPos> anchors,BlockPos origin){
        if(anchors.isEmpty()||!beams.contains(drum))return new int[0];
        var parent=new HashMap<BlockPos,BlockPos>();var children=new HashMap<BlockPos,List<BlockPos>>();
        var queue=new ArrayDeque<BlockPos>();queue.add(drum);parent.put(drum,drum);
        while(!queue.isEmpty()){
            var p=queue.remove();
            for(var d:Direction.Plane.HORIZONTAL){var q=p.relative(d);if(!beams.contains(q)||parent.containsKey(q))continue;
                parent.put(q,p);children.computeIfAbsent(p,k->new ArrayList<>()).add(q);queue.add(q);}
        }
        var wanted=new HashSet<>(anchors);var used=new HashSet<BlockPos>();used.add(drum);
        for(var p:wanted){
            if(!parent.containsKey(p))return new int[0];
            while(used.add(p))p=parent.get(p);
        }
        var walk=new ArrayList<BlockPos>();walk.add(drum);walk(drum,children,used,wanted,walk);
        var corners=new ArrayList<BlockPos>();corners.add(drum);int dx=0,dz=0;
        for(int j=1;j<walk.size();j++){
            var a=walk.get(j-1);var b=walk.get(j);int x=b.getX()-a.getX(),z=b.getZ()-a.getZ();
            if(j>1&&(x!=dx||z!=dz))corners.add(a);
            dx=x;dz=z;
        }
        if(walk.size()>1)corners.add(walk.getLast());
        int[] coords=new int[corners.size()*2];int i=0;
        for(var c:corners){coords[i++]=c.getX()-origin.getX();coords[i++]=c.getZ()-origin.getZ();}
        return coords;
    }
    private static void walk(BlockPos p,Map<BlockPos,List<BlockPos>> children,Set<BlockPos> used,Set<BlockPos> wanted,List<BlockPos> path){
        wanted.remove(p);
        for(var k:children.getOrDefault(p,List.of())){
            if(wanted.isEmpty())return;if(!used.contains(k))continue;
            path.add(k);walk(k,children,used,wanted,path);if(!wanted.isEmpty())path.add(p);
        }
    }
    private ForgeRope(){}
}
