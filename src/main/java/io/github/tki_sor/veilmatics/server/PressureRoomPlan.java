package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/// The handbook slices a real, otherwise sealed structure; the removed display
/// plates are not holes in the simulated specimen or a prescribed building size.
public final class PressureRoomPlan {
    public record Exhibit(Map<BlockPos,BlockState> shell,Map<BlockPos,BlockState> section,VoxelPlant.Bounds bounds,
                          int cells,int compartments,int plates,int hatches,int capacity){}
    public static Exhibit make(boolean stepped){
        var p=BlockPos.ZERO;var c=p.offset(1,1,-2);
        var interior=new HashSet<BlockPos>();interior.add(p);
        if(stepped)interior.addAll(Set.of(p.offset(2,0,0),p.offset(3,0,0),p.offset(3,0,1),p.offset(3,1,1)));
        var raw=new LinkedHashMap<BlockPos,BlockState>();
        for(var cell:interior)for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++){
            var q=cell.offset(x,y,z);if(!interior.contains(q))raw.put(q,PRESSURE_SHELL.get().defaultBlockState());
        }
        var hatch=PRESSURE_MANWAY.get().defaultBlockState();raw.put(p.north(),hatch.setValue(PressureVessel.Manway.FACING,Direction.NORTH));
        if(stepped){raw.put(p.offset(3,0,-1),hatch.setValue(PressureVessel.Manway.FACING,Direction.NORTH));raw.put(p.offset(4,0,1),hatch.setValue(PressureVessel.Manway.FACING,Direction.EAST));}
        raw.put(c,AIR_MANIFOLD.get().defaultBlockState());raw.put(c.west(),AIR_BOTTLE_DOCK.get().defaultBlockState()
            .setValue(PneumaticBlock.Dock.DECANT,true).setValue(PneumaticBlock.Dock.FACING,Direction.WEST));
        raw.put(c.east(),AIR_EXPANDER.get().defaultBlockState().setValue(PneumaticBlock.Port.FACING,Direction.NORTH));
        var shape=VoxelPlant.preview(c,raw.get(c),q->raw.getOrDefault(q,Blocks.AIR.defaultBlockState()));
        var plan=PressureVessel.plan(shape);int n=plan.rooms().stream().mapToInt(r->r.air().size()).sum();
        if(!shape.formed()||n!=interior.size())throw new IllegalStateException("Display vessel is not sealed");
        var full=new LinkedHashMap<BlockPos,BlockState>();var cut=new LinkedHashMap<BlockPos,BlockState>();
        for(var part:shape.parts().values()){
            var pos=part.pos();var state=VoxelPlant.projected(shape,part,part.state());full.put(pos,state);
            // Remove the roof only where it covers storage; leave a strip of
            // transverse plates so the shared wall and stepped crown stay readable.
            if(interior.stream().anyMatch(q->q.getX()==pos.getX()&&q.getZ()==pos.getZ()&&pos.getY()>q.getY()))continue;
            cut.put(pos,state);
        }
        // Re-dress the open section edges without recalculating a "leaking" work state.
        var dressed=new LinkedHashMap<>(cut);
        for(var e:cut.entrySet()){
            var pos=e.getKey();var state=e.getValue();int joins=0;for(var d:Direction.values())
                if(VoxelPlantBlock.structuralJoint(state,d,cut.get(pos.relative(d))))joins|=1<<d.get3DDataValue();
            dressed.put(pos,((VoxelPlantBlock)state.getBlock()).formSurface(VoxelPlantBlock.shell(state,true,joins),pos,cut::get));
        }
        return new Exhibit(Map.copyOf(full),Map.copyOf(dressed),shape.bounds(),n,plan.rooms().size(),shape.count("pressure_skin"),
                            shape.count("vessel_manway"),n*PressureVessel.PER_CELL);
    }
    private PressureRoomPlan(){}
}
