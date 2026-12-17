package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/// A physical powered slide can serve several fixtures in sequence. Its durable
/// address lives on the ways, not on the fixture that most recently called it.
final class ToolTraverse {
    static final int TRAVEL_J=200;
    final BlockPos tool;final List<BlockPos> rails;final Map<BlockPos,Integer> docks;
    final int home;int car;@Nullable BlockPos target,lastFinished;
    ToolTraverse(BlockPos tool,List<BlockPos> rails,int home,Map<BlockPos,Integer> docks){
        this.tool=tool;this.rails=List.copyOf(rails);this.home=home;this.docks=Map.copyOf(docks);this.car=home;
    }
    static boolean touchesWay(VoxelPlant.Snapshot s,BlockPos p){
        var part=s.parts().get(p);
        if(part==null)return false;
        for(var d:Direction.values()){
            var b=s.parts().get(p.relative(d));
            if(b!=null&&b.role().equals("traverse")&&VoxelPlantBlock.structuralJoint(part.state(),d,b.state()))return true;
        }
        return false;
    }
    static List<ToolTraverse> build(VoxelPlant.Snapshot s,List<BlockPos> beds,List<BlockPos> tools){
        var free=new TreeSet<BlockPos>();for(var part:s.parts().values())if(part.role().equals("traverse"))free.add(part.pos());
        var result=new ArrayList<ToolTraverse>();var assigned=new HashSet<BlockPos>();var assignedBeds=new HashSet<BlockPos>();
        while(!free.isEmpty()){
            var seed=free.first();var st=s.parts().get(seed).state();var axis=st.getValue(TraverseWayBlock.AXIS);
            var positive=Direction.fromAxisAndDirection(axis,Direction.AxisDirection.POSITIVE);var front=seed;
            while(free.contains(front.relative(positive.getOpposite()))&&s.parts().get(front.relative(positive.getOpposite())).state().getValue(TraverseWayBlock.AXIS)==axis)front=front.relative(positive.getOpposite());
            var rails=new ArrayList<BlockPos>();
            for(var p=front;free.contains(p)&&s.parts().get(p).state().getValue(TraverseWayBlock.AXIS)==axis;p=p.relative(positive)){free.remove(p);rails.add(p);}
            BlockPos motor=null;int home=-1;
            for(var tool:tools)if(!assigned.contains(tool)){
                int n=contact(s,rails,tool);if(n>=0){motor=tool;home=n;break;}
            }
            if(motor==null)continue;
            var seats=new TreeMap<BlockPos,Integer>();for(var bed:beds)if(!assignedBeds.contains(bed)){int n=contact(s,rails,bed);if(n>=0)seats.put(bed,n);}
            if(seats.isEmpty())continue;assigned.add(motor);assignedBeds.addAll(seats.keySet());result.add(new ToolTraverse(motor,rails,home,seats));
        }
        return result;
    }
    private static int contact(VoxelPlant.Snapshot s,List<BlockPos> rails,BlockPos p){
        var part=s.parts().get(p);
        for(int i=0;i<rails.size();i++)for(var d:Direction.values()){
            if(!p.relative(d).equals(rails.get(i)))continue;
            if(VoxelPlantBlock.structuralJoint(part.state(),d,s.parts().get(rails.get(i)).state()))return i;
        }
        return -1;
    }
    void restore(ServerLevel l){
        for(int i=0;i<rails.size();i++){var b=ProcessBuffer.get(l,rails.get(i),false);if(b!=null&&tool.equals(b.toolCar)){car=i;return;}}
        car=home;park(l,rails.get(car),tool,1);
    }
    static void park(ServerLevel l,BlockPos p,@Nullable BlockPos head,int sign){
        var b=ProcessBuffer.get(l,p,false);if(b==null)return;b.toolCar=head;b.setChanged();
        ProcessBuffer.signal(l,p,ProcessBuffer.IDLE,head==null?0:Math.max(1,sign),false);
    }
    boolean docked(BlockPos seat){return Objects.equals(docks.get(seat),car);}
    int advance(ServerLevel l,BlockPos drive,BlockPos seat,int peak,VoxelPlant.Snapshot shape){
        var to=docks.get(seat);if(to==null||to==car)return 0;int dir=Integer.compare(to,car),next=car+dir;
        var a=ProcessBuffer.get(l,rails.get(car),false);var b=ProcessBuffer.get(l,rails.get(next),false);
        if(a==null||b==null||!tool.equals(a.toolCar)||b.toolCar!=null)return 0;
        if(PowerCableBlock.transfer(l,drive,null,TRAVEL_J,peak,false)<TRAVEL_J)return 0;
        int paid=PowerCableBlock.transfer(l,drive,null,TRAVEL_J,peak,true);
        if(paid<TRAVEL_J||a.isRemoved()||b.isRemoved()||VoxelPlant.read(l,drive)!=shape)return paid;
        park(l,rails.get(car),null,0);car=next;park(l,rails.get(car),tool,dir>0?2:3);return paid;
    }
}
