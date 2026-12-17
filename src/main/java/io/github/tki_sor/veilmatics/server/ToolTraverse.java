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
    private final int[][] incoming;private final boolean[] serviceable;private final int[] nextToward;private int cachedDock=-1;
    private final int[] districts;private final int district;private boolean trackOccupied;
    final int home;int car;@Nullable BlockPos target,lastFinished;
    ToolTraverse(BlockPos tool,List<BlockPos> rails,int home,Map<BlockPos,Integer> docks,int[][] permitted,int[][] incoming,int[] districts,int district){
        this.tool=tool;this.rails=List.copyOf(rails);this.home=home;this.docks=Map.copyOf(docks);this.car=home;this.districts=districts;this.district=district;nextToward=new int[rails.size()];this.incoming=incoming;
        // One flood when the actual route changes. Empty production ticks never
        // rescan the footprint, and an inactive branch cannot repeatedly call the carriage.
        serviceable=new boolean[rails.size()];serviceable[home]=true;var q=new ArrayDeque<Integer>();q.add(home);
        while(!q.isEmpty()){int a=q.removeFirst();for(int n:permitted[a])if(!serviceable[n]&&districts[n]==district){serviceable[n]=true;q.addLast(n);}}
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
            // Capture each physical track exactly once per topology change. There
            // is no scan of the surrounding footprint or route search per tick.
            var cells=new TreeSet<BlockPos>();var scan=new ArrayDeque<BlockPos>();
            var seed=free.pollFirst();scan.add(seed);cells.add(seed);
            while(!scan.isEmpty()){
                var p=scan.removeFirst();var st=s.parts().get(p).state();
                for(var d:Direction.values()){
                    var q=p.relative(d);
                    if(free.contains(q)&&TraverseTrack.joins(st,d,s.parts().get(q).state())){
                        free.remove(q);cells.add(q);scan.addLast(q);
                    }
                }
            }
            var rails=List.copyOf(cells);var index=new HashMap<BlockPos,Integer>();
            for(int k=0;k<rails.size();k++)index.put(rails.get(k),k);
            var neighbors=new int[rails.size()][];
            for(int k=0;k<rails.size();k++){
                var p=rails.get(k);var st=s.parts().get(p).state();var exits=new int[6];int n=0;
                for(var d:Direction.values()){
                    var q=p.relative(d);var other=index.get(q);
                    if(other!=null&&TraverseTrack.joins(st,d,s.parts().get(q).state()))exits[n++]=other;
                }
                neighbors[k]=Arrays.copyOf(exits,n);
            }
            // Ownership follows every physically fitted rail; the position of a
            // spring turnout only changes which branch can be entered from here.
            int[][] permitted=new int[rails.size()][],incoming=new int[rails.size()][];
            var arrivals=new ArrayList<ArrayList<Integer>>();for(int i=0;i<rails.size();i++)arrivals.add(new ArrayList<>());
            for(int i=0;i<rails.size();i++){var at=rails.get(i);var state=s.parts().get(at).state();int[] exits=new int[neighbors[i].length];int n=0;
                for(int j:neighbors[i]){var delta=rails.get(j).subtract(at);var face=Direction.getNearest(delta.getX(),delta.getY(),delta.getZ(),Direction.EAST);
                    if(state.getBlock() instanceof SpindleTurnoutBlock sw&&!sw.dispatch(state,face))continue;
                    exits[n++]=j;arrivals.get(j).add(i);}
                permitted[i]=Arrays.copyOf(exits,n);}
            for(int i=0;i<rails.size();i++)incoming[i]=arrivals.get(i).stream().mapToInt(Integer::intValue).toArray();
            // Each installed spindle occupies its own home saddle. A multi-
            // source flood over real track edges splits the connected works into
            // work districts; adding a head can now increase productive capacity.
            // Stable source order also resolves equidistant bays after a reload.
            var motors=new ArrayList<BlockPos>();var homes=new ArrayList<Integer>();
            var usedHome=new HashSet<Integer>();var frontier=new ArrayDeque<Integer>();
            int[] owner=new int[rails.size()],distance=new int[rails.size()];Arrays.fill(owner,-1);
            for(var motor:tools)if(!assigned.contains(motor)){
                int h=contact(s,index,motor,usedHome);
                if(h<0)continue;int id=motors.size();motors.add(motor);homes.add(h);
                usedHome.add(h);owner[h]=id;distance[h]=0;frontier.addLast(h);
            }
            if(motors.isEmpty())continue;
            while(!frontier.isEmpty()){
                int at=frontier.removeFirst();for(int near:neighbors[at])if(owner[near]<0){
                    owner[near]=owner[at];distance[near]=distance[at]+1;frontier.addLast(near);
                }
            }
            var assignments=new ArrayList<Map<BlockPos,Integer>>();
            for(int i=0;i<motors.size();i++)assignments.add(new TreeMap<>());
            for(var bed:beds)if(!assignedBeds.contains(bed)){
                var part=s.parts().get(bed);int dock=-1;
                for(var face:Direction.values()){
                    var q=bed.relative(face);var option=index.get(q);
                    if(option==null||!VoxelPlantBlock.structuralJoint(part.state(),face,s.parts().get(q).state()))continue;
                    if(dock<0||distance[option]<distance[dock]||distance[option]==distance[dock]&&option<dock)dock=option;
                }
                if(dock>=0){assignments.get(owner[dock]).put(bed,dock);assignedBeds.add(bed);}
            }
            for(int id=0;id<motors.size();id++)if(!assignments.get(id).isEmpty()){
                assigned.add(motors.get(id));
                result.add(new ToolTraverse(motors.get(id),rails,homes.get(id),assignments.get(id),permitted,incoming,owner,id));
            }
        }
        return result;
    }
    private static int contact(VoxelPlant.Snapshot s,Map<BlockPos,Integer> index,BlockPos p,Set<Integer> unavailable){
        var part=s.parts().get(p);int first=Integer.MAX_VALUE;
        for(var d:Direction.values()){
            var q=p.relative(d);var dock=index.get(q);
            if(dock!=null&&!unavailable.contains(dock)&&VoxelPlantBlock.structuralJoint(part.state(),d,s.parts().get(q).state()))first=Math.min(first,dock);
        }
        return first==Integer.MAX_VALUE?-1:first;
    }
    private int nextCell(int dock){
        if(cachedDock!=dock){
            cachedDock=dock;Arrays.fill(nextToward,-1);nextToward[dock]=dock;
            var frontier=new ArrayDeque<Integer>();frontier.add(dock);
            while(!frontier.isEmpty()){
                int at=frontier.removeFirst();
                for(int n:incoming[at])if(districts[n]==district&&nextToward[n]<0){
                    nextToward[n]=at;frontier.addLast(n);
                }
            }
        }
        return car<0?-1:nextToward[car];
    }
    void restore(ServerLevel l){
        for(int i=0;i<rails.size();i++){var b=ProcessBuffer.get(l,rails.get(i),false);if(b!=null&&tool.equals(b.toolCar)){car=i;return;}}
        car=-1;land(l);
    }
    private boolean land(ServerLevel l){
        if(car>=0)return true;
        var saddle=ProcessBuffer.get(l,rails.get(home),false);
        if(saddle==null||saddle.toolCar!=null){trackOccupied=true;return false;}
        car=home;park(l,rails.get(car),tool,1);return true;
    }
    /// A layout change may place a parked car outside its new district. It must
    /// travel back through genuinely unoccupied cells; never teleport it, move
    /// another carriage or debit the drive while no physical route exists.
    private int reentry(ServerLevel l,int dock){
        int[] back=new int[rails.size()];Arrays.fill(back,-1);var queue=new ArrayDeque<Integer>();
        if(!clear(l,dock))return -1;
        queue.add(dock);back[dock]=dock;
        while(!queue.isEmpty()){
            int at=queue.removeFirst();
            for(int n:incoming[at]){
                if(n==car)return at;
                if(back[n]<0&&clear(l,n)){back[n]=at;queue.addLast(n);}
            }
        }
        return -1;
    }
    private boolean clear(ServerLevel l,int i){
        var b=ProcessBuffer.get(l,rails.get(i),false);return b!=null&&(b.toolCar==null||tool.equals(b.toolCar));
    }
    boolean owns(BlockPos p){
        int at=rails.indexOf(p);return at>=0&&districts[at]==district;
    }
    boolean serves(BlockPos seat){var dock=docks.get(seat);return dock!=null&&serviceable[dock];}
    boolean trackOccupied(){return trackOccupied;}
    static void park(ServerLevel l,BlockPos p,@Nullable BlockPos head,int sign){
        var b=ProcessBuffer.get(l,p,false);if(b==null)return;b.toolCar=head;b.setChanged();
        ProcessBuffer.signal(l,p,ProcessBuffer.IDLE,head==null?0:Math.max(1,sign),false);
    }
    boolean docked(BlockPos seat){return Objects.equals(docks.get(seat),car);}
    int advance(ServerLevel l,BlockPos drive,BlockPos seat,int peak,VoxelPlant.Snapshot shape){
        trackOccupied=false;var to=docks.get(seat);if(to==null||!land(l)||to==car)return 0;
        int next=nextCell(to);
        if(next<0 || !clear(l,next)){
            next=reentry(l,to);
            if(next<0){trackOccupied=true;return 0;}
        }
        var step=rails.get(next).subtract(rails.get(car));var direction=Direction.getNearest(step.getX(),step.getY(),step.getZ(),Direction.EAST);
        var a=ProcessBuffer.get(l,rails.get(car),false);var b=ProcessBuffer.get(l,rails.get(next),false);
        if(a==null||b==null||!tool.equals(a.toolCar)||b.toolCar!=null)return 0;
        if(PowerCableBlock.transfer(l,drive,null,TRAVEL_J,peak,false)<TRAVEL_J)return 0;
        int paid=PowerCableBlock.transfer(l,drive,null,TRAVEL_J,peak,true);
        if(paid<TRAVEL_J||a.isRemoved()||b.isRemoved()||VoxelPlant.read(l,drive)!=shape)return paid;
        park(l,rails.get(car),null,0);car=next;park(l,rails.get(car),tool,4+direction.get3DDataValue());return paid;
    }
}
