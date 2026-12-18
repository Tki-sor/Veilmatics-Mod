package io.github.tki_sor.veilmatics.server;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/// The hook works over real sections at its own station. A long narrow bath may
/// hold plenty of water but it still cannot immerse a wide forging.
public final class QuenchFloor {
    static final Direction[] SIDES={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
    static boolean role(VoxelPlant.Snapshot s,BlockPos p,String id){var a=s.parts().get(p);return a!=null&&a.role().equals(id);}
    public record Pipe(BlockPos pos,Direction face){}
    public record Layout(BlockPos hook,BlockPos seat,Direction output,List<BlockPos> floor,
            List<Pipe> pipes,List<BlockPos> drains,Map<BlockPos,Direction> aprons,List<BlockPos> ring){
        // Four real sections carry the wide slings. The high bit in the
        // cached surface mask lets the client center the hook over this very bay.
        int mask(BlockPos p,Set<BlockPos> cells){
            int m=ring.contains(p)?16:0;
            for(int i=0;i<SIDES.length;i++)if(cells.contains(p.relative(SIDES[i])))m|=1<<i;
            return m;
        }
        int[] geometry(){
            int[] out=new int[2+3*floor.size()];out[0]=drop();out[1]=capacity();
            var cells=new HashSet<>(floor);int j=2;
            for(var p:floor){out[j++]=p.getX()-hook.getX();out[j++]=p.getZ()-hook.getZ();out[j++]=mask(p,cells);}
            return out;
        }
        public int capacity(){return floor.size()*250;}
        public int drop(){return hook.getY()-seat.getY();}
        public boolean clear(ServerLevel l,int kind){
            if(kind==2&&ring.size()!=4)return false;
            for(var p:kind==2?ring:List.of(seat))for(int h=1;h<=drop();h++){
                var q=p.above(h);if(q.equals(hook))continue;
                if(!l.isLoaded(q)||!l.getBlockState(q).getCollisionShape(l,q).isEmpty()||!l.getFluidState(q).isEmpty())return false;
            }
            return true;
        }
    }
    static @Nullable Layout read(VoxelPlant.Snapshot s){
        BlockPos h=s.core();if(h==null||!role(s,h,"quench_hook"))return null;int y=h.getY()-1;BlockPos bed=null;
        for(;y>=s.bounds().min().getY();--y){var p=new BlockPos(h.getX(),y,h.getZ());if(role(s,p,"quench_trough")){bed=p;break;}if(s.parts().containsKey(p))return null;}
        if(bed==null)return null;
        var floor=new LinkedHashSet<BlockPos>();var q=new ArrayDeque<BlockPos>();q.add(bed);
        while(!q.isEmpty()){var p=q.removeFirst();if(!floor.add(p))continue;for(var d:SIDES){var n=p.relative(d);if(role(s,n,"quench_trough")&&!floor.contains(n))q.addLast(n);}}
        if(floor.size()<2)return null;
        var pipes=new ArrayList<Pipe>();var drains=new LinkedHashSet<BlockPos>();var aprons=new HashMap<BlockPos,Direction>();
        for(var part:s.parts().values()){
            if(!part.role().equals("quench_apron")&&!part.role().equals("quench_manifold")&&!part.role().equals("quench_drain"))continue;
            var d=part.state().getValue(QuenchParts.Face.FACING);
            if(!part.exposed(d)||!floor.contains(part.pos().relative(d.getOpposite())))continue;
            if(part.role().equals("quench_drain"))drains.add(part.pos().relative(d));else if(part.role().equals("quench_manifold"))pipes.add(new Pipe(part.pos(),d));else aprons.put(part.pos(),d);
        }
        if(pipes.isEmpty()||aprons.isEmpty()&&s.count(ForgeTongs.PICK)==0)return null;
        // Pick a real 2x2 under the hook. With several alternatives the hook's
        // orientation sets the first candidate; rotating it really changes the reach.
        Direction dir=s.parts().get(h).state().getValue(QuenchParts.Face.FACING);List<BlockPos> square=List.of();
        for(int k=0;k<4;k++){var side=dir.getClockWise();var f=bed.relative(dir);var g=bed.relative(side);var fg=f.relative(side);
            if(floor.contains(f)&&floor.contains(g)&&floor.contains(fg)){square=List.of(bed,f,g,fg);break;}dir=side;}
        var result=new Layout(h,bed,s.parts().get(h).state().getValue(QuenchParts.Face.FACING),List.copyOf(floor),List.copyOf(pipes),List.copyOf(drains),Map.copyOf(aprons),square);
        return !aprons.isEmpty()||!ForgeTongs.Track.build(s,result).berths().isEmpty()?result:null;
    }
    private QuenchFloor(){}
}
