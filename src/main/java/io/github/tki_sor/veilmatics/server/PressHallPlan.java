package io.github.tki_sor.veilmatics.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// Structural compiler only. Empty cells in the machine's bounding volume
/// are not members. Each bay consumes two real thrust paths and one clear die.
public record PressHallPlan(List<Bay> bays, List<Edge> crownEdges) {
    public static final String FAMILY="press_hall", COLUMN="press_column", BEAM="press_beam", RAM="press_ram", BED="press_bed", ECCENTRIC="press_eccentric";
    public static final int MAX_STROKE=6, BRIDGE_REACH=7;
    public record Edge(BlockPos from,BlockPos to) {}
    public record Drive(BlockPos port,Direction shaftFace){}
    public record Bay(BlockPos die,BlockPos ram,BlockPos left,BlockPos right,int span,@Nullable Drive drive) {
        public int workJ(){return 3600+600*(span-2);}
        public AABB stroke(){return stroke(PressDieWork.FLAT);}
        public AABB stroke(PressDieWork job){double rim=job==PressDieWork.CROWN?1/16d:3/16d;
            return new AABB(die.getX()+rim,die.getY()+1,die.getZ()+rim,die.getX()+1-rim,ram.getY(),die.getZ()+1-rim);}
    }
    public PressHallPlan { bays=List.copyOf(bays); crownEdges=List.copyOf(crownEdges); }

    public static PressHallPlan read(VoxelPlant.Snapshot shape) {
        var cells=shape.parts();
        var healthy=new ArrayList<Bay>();var edges=new ArrayList<Edge>();
        if(!FAMILY.equals(shape.family()))return new PressHallPlan(healthy,edges);
        var columns=new HashSet<BlockPos>();
        for(var part:cells.values())if(BEAM.equals(part.role())){
            var p=part.pos();
            if(joint(cells,p,Direction.DOWN)&&role(cells,p.below(),COLUMN)
                 &&joint(cells,p.below(),Direction.DOWN)&&role(cells,p.below(2),COLUMN))columns.add(p);
            for(var d:List.of(Direction.EAST,Direction.SOUTH)){
                var to=p.relative(d);
                if(role(cells,to,BEAM)&&joint(cells,p,d))edges.add(new Edge(p,to));
            }
        }
        var crown=new LinkedHashMap<BlockPos,List<BlockPos>>();
        for(var ram:cells.values())if(RAM.equals(ram.role())){
            var p=ram.pos();var roof=p.above();
            if(!role(cells,roof,BEAM)||!joint(cells,p,Direction.UP))continue;
            var supports=crown.computeIfAbsent(roof,k->supports(cells,columns,k));
            var pair=brace(roof,supports);if(pair==null)continue;
            for(int n=2;n<=MAX_STROKE;n++){
                var die=p.below(n);
                if(cells.containsKey(p.below(n-1)))break;
                if(role(cells,die,BED)){healthy.add(new Bay(die,p,pair.get(0),pair.get(1),n,drive(cells,p)));break;}
                if(cells.containsKey(die))break;
            }
        }
        var byDie=new LinkedHashMap<BlockPos,Bay>();
        healthy.stream().sorted(Comparator.comparingLong(o->o.die.asLong())).forEach(b->byDie.putIfAbsent(b.die,b));
        return new PressHallPlan(new ArrayList<>(byDie.values()),edges);
    }
    private static @Nullable Drive drive(Map<BlockPos,VoxelPlant.Part> cells,BlockPos ram){
        for(var outward:Direction.Plane.HORIZONTAL){
            var port=ram.relative(outward);var part=cells.get(port);
            if(part!=null&&ECCENTRIC.equals(part.role())&&joint(cells,ram,outward)&&part.exposed(outward)
                    &&part.state().getValue(PressHallEccentricBlock.FACING)==outward)return new Drive(port,outward);
        }
        return null;
    }
    private record Visit(BlockPos pos,int dist){}
    private static List<BlockPos> supports(Map<BlockPos,VoxelPlant.Part> cells, Set<BlockPos> columns,BlockPos roof){
        var queue=new ArrayDeque<Visit>();var seen=new HashSet<BlockPos>();var supports=new ArrayList<BlockPos>();
        queue.add(new Visit(roof,0));seen.add(roof);
        while(!queue.isEmpty()){
            var step=queue.removeFirst();
            if(columns.contains(step.pos))supports.add(step.pos);
            if(step.dist==BRIDGE_REACH)continue;
            for(var d:Direction.Plane.HORIZONTAL){
                var to=step.pos.relative(d);
                if(role(cells,to,BEAM)&&joint(cells,step.pos,d)&&seen.add(to))queue.addLast(new Visit(to,step.dist+1));
            }
        }return supports;
    }
    private static @Nullable List<BlockPos> brace(BlockPos p,List<BlockPos> supports){
        for(int i=0;i<supports.size();i++)for(int j=i+1;j<supports.size();j++){
            var a=supports.get(i);var b=supports.get(j);
            int ax=a.getX()-p.getX(),bx=b.getX()-p.getX(),az=a.getZ()-p.getZ(),bz=b.getZ()-p.getZ();
            if(ax*bx+az*bz<=0)return List.of(a,b);
        }return null;
    }
    private static boolean role(Map<BlockPos,VoxelPlant.Part> cells,BlockPos p,String role){
        var part=cells.get(p);return part!=null&&role.equals(part.role());
    }
    private static boolean joint(Map<BlockPos,VoxelPlant.Part> cells,BlockPos p,Direction d){
        var near=cells.get(p);var far=cells.get(p.relative(d));
        return near!=null&&far!=null&&!near.exposed(d)&&!far.exposed(d.getOpposite());
    }
}
