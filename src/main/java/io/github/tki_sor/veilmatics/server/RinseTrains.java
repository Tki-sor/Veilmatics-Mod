package io.github.tki_sor.veilmatics.server;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// A physical route through the exchange bed. One pump cannot count every
/// column in the room: a branch must actually connect the filter to its head.
public final class RinseTrains {
    private RinseTrains(){}
    public static final int PRODUCT=200, DRUM=ProcessWater.CANISTER_MB, CARBON_USES=DRUM/PRODUCT, RINSE=250;
    public static int drawMb(int beds){return beds<=1?250:225;}
    public static int workJ(int beds){return beds<=1?1600:2000;}
    record Train(BlockPos bed,BlockPos head,BlockPos charcoal,BlockPos canisters,List<BlockPos> route){}
    private record Path(BlockPos p,List<BlockPos> route){}
    static List<Train> find(VoxelPlant.Snapshot s){
        if(!s.formed()||s.count("carbon_filter")==0||s.count("ion_column")==0||s.count("rinse_head")==0)return List.of();
        var result=new ArrayList<Train>();
        for(var head:s.parts().values()){
            if(!head.role().equals("rinse_head"))continue;
            var direction=head.state().getValue(RinsePart.Mouth.FACING);if(!head.exposed(direction))continue;
            var canisters=head.pos().relative(direction);
            // The shortest open physical path wins. If it contains a second exchange
            // column, the reject gets a polishing pass before leaving the station.
            var seen=new HashSet<BlockPos>();seen.add(head.pos());
            var queue=new ArrayDeque<Path>();queue.add(new Path(head.pos(),List.of()));
            boolean linked=false;
            while(!queue.isEmpty()&&!linked){
                var a=queue.remove();var from=s.parts().get(a.p);
                for(var dir:Direction.values()){
                    if(from.exposed(dir))continue;
                    var np=a.p.relative(dir);var next=s.parts().get(np);
                    if(next==null||seen.contains(np))continue;
                    if(next.role().equals("carbon_filter")&&!a.route.isEmpty()){
                        var f=next.state().getValue(RinsePart.Mouth.FACING);
                        if(!next.exposed(f))continue;
                        result.add(new Train(np,head.pos(),np.relative(f),canisters,a.route));linked=true;break;
                    }
                    if(next.role().equals("ion_column")&&a.route.size()<8){
                        seen.add(np);var nr=new ArrayList<>(a.route);nr.add(np);queue.add(new Path(np,List.copyOf(nr)));}
                }
            }
        }
        result.sort(Comparator.comparingLong(t->t.head.asLong()));return List.copyOf(result);
    }
    static @Nullable BlockPos rinseCrate(Level world,BlockPos bath){
        if(!(world instanceof ServerLevel l))return null;
        for(var face:Direction.values()){
            var pos=bath.relative(face);var st=PowerCableBlock.loaded(l,pos);
            if(st==null||!(st.getBlock() instanceof RinsePart.Mouth m)||!m.dispenser||st.getValue(RinsePart.Mouth.FACING)!=face||l.hasNeighborSignal(pos))continue;
            // A formed filling line cannot also be a decanter for a nearby machine.
            if(VoxelPlant.read(l,pos).formed())continue;
            return pos.relative(face);
        }
        return null;
    }
}
