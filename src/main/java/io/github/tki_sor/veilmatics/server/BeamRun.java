package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.shapes.*;
import net.minecraft.world.level.block.Block;

/// One clamped length under one actual bridge. Each paid cut has its own
/// position. Holes between supports are useful; a crossing solid is not.
record BeamRun(BlockPos bed,BlockPos stop,Direction axis,int length,List<BlockPos> exit){
    static final int SETUP_J=4_000,CUT_J=3_000,LIMIT=8;
    int capacity(){return Math.min(length,LIMIT);}
    static int budget(int count){return SETUP_J+count*CUT_J;}
    int nextBoundary(int paid,int count){return paid<SETUP_J?SETUP_J:Math.min(budget(count),SETUP_J+((paid-SETUP_J)/CUT_J+1)*CUT_J);}
    BlockPos contact(int paid,int count){
        if(paid<SETUP_J)return bed;
        int cut=Math.min(count,1+(paid-SETUP_J)/CUT_J);return bed.relative(axis,(length*cut+count-1)/count);
    }
    private static final VoxelShape NORTH_BAR=Block.box(5.8,12.7,0,10.2,16,16),EAST_BAR=Block.box(0,12.7,5.8,16,16,10.2);
    private boolean space(ServerLevel l,BlockPos floor){
        if(!open(l,floor.above()))return false;
        if(floor.equals(bed)||floor.equals(stop))return true;
        if(!l.isLoaded(floor)||!l.getFluidState(floor).isEmpty())return false;
        var shape=l.getBlockState(floor).getCollisionShape(l,floor);
        return !Shapes.joinIsNotEmpty(shape,axis.getAxis()==Direction.Axis.X?EAST_BAR:NORTH_BAR,BooleanOp.AND);
    }
    boolean clear(ServerLevel l,BlockPos point,boolean whole){
        if(!whole)return space(l,point);
        for(int i=0;i<=length;i++)if(!space(l,bed.relative(axis,i)))return false;return true;
    }
    private static boolean open(ServerLevel l,BlockPos at){return l.isLoaded(at)&&l.getBlockState(at).getCollisionShape(l,at).isEmpty()&&l.getFluidState(at).isEmpty();}
    static Map<BlockPos,BeamRun> fit(VoxelPlant.Snapshot s,PortalTraverse guide){
        var result=new HashMap<BlockPos,BeamRun>();var held=new HashSet<BlockPos>();var ends=new TreeSet<BlockPos>();
        for(var part:s.parts().values())if(part.role().equals("beam_steady")&&guide.inside(part.pos()))ends.add(part.pos());
        for(var end:ends){
            var part=s.parts().get(end);var nose=part.state().getValue(BeamSteadyBlock.FACING);if(!part.exposed(nose.getOpposite()))continue;
            for(int n=1;;n++){
                var q=end.relative(nose,n);if(!guide.inside(q))break;
                if(guide.seats.contains(q)){
                    if(n<2||result.containsKey(q)||!s.parts().get(q).role().equals("fixture"))break;
                    var cells=new ArrayList<BlockPos>();for(int k=0;k<=n;k++)cells.add(end.relative(nose,k));
                    if(Collections.disjoint(held,cells)){
                        held.addAll(cells);result.put(q,new BeamRun(q,end,nose.getOpposite(),n,List.of(end.relative(nose.getOpposite()))));
                    }
                    break;
                }
                var here=s.parts().get(q);if(here!=null&&(here.role().equals("beam_steady")||here.role().equals("pipe_vise")||here.role().equals("rotary_fixture")))break;
            }
        }
        return Map.copyOf(result);
    }
}
