package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.EngineHouseBlock.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.state.BlockState;

/// Two legal floor plans for the catalogue. The mechanism reads the actual
/// part graph, never a bounding box or either of these sample patterns.
public final class EngineHallLayout{
    public record Layout(Map<BlockPos,BlockState> raw,Map<BlockPos,BlockState> display,int[] scene,Direction.Axis axis,boolean large,int teeth,int perWindow,int banks){}
    public static Layout sample(boolean large){
        var raw=new LinkedHashMap<BlockPos,BlockState>();var c=BlockPos.ZERO;int width=large?2:1;
        raw.put(c,ENGINE_MAIN_BEARING.get().defaultBlockState().setValue(Axial.AXIS,Axis.X));
        raw.put(c.north(),ENGINE_STEAM_CHEST.get().defaultBlockState().setValue(Fitting.FACE,NORTH));
        raw.put(c.south(),ENGINE_EXHAUST_HOOD.get().defaultBlockState().setValue(Fitting.FACE,SOUTH));
        raw.put(c.west(width),ENGINE_OUTPUT_BEARING.get().defaultBlockState().setValue(Fitting.FACE,WEST));
        var crank=ENGINE_CRANK_THROW.get().defaultBlockState().setValue(Axial.AXIS,Axis.X);
        raw.put(c.east(),crank);var rail=CROSSHEAD_GUIDE.get().defaultBlockState();
        for(int i=1;i<2*width;i++)raw.put(c.above(i),rail.setValue(Axial.AXIS,Axis.Y));
        raw.put(c.above(2*width),POWER_CYLINDER.get().defaultBlockState().setValue(Fitting.FACE,DOWN));
        if(large){
            raw.put(c.west(),crank);raw.put(c.east(2),ENGINE_OUTPUT_BEARING.get().defaultBlockState().setValue(Fitting.FACE,EAST));
            for(var side:List.of(NORTH,SOUTH)){
                var journal=side==NORTH?c.east():c.west();
                raw.put(journal.relative(side),rail.setValue(Axial.AXIS,Axis.Z));
                raw.put(journal.relative(side,2),POWER_CYLINDER.get().defaultBlockState().setValue(Fitting.FACE,side.getOpposite()));
            }
        }
        var baked=new LinkedHashMap<BlockPos,BlockState>();var parts=new LinkedHashMap<BlockPos,VoxelPlant.Part>();
        raw.forEach((p,s)->{int joined=0;for(var face:Direction.values())if(VoxelPlantBlock.structuralJoint(s,face,raw.get(p.relative(face))))joined|=1<<face.get3DDataValue();
            var b=(VoxelPlantBlock)s.getBlock();baked.put(p,b.formSurface(VoxelPlantBlock.shell(s,true,joined),p,raw::get));parts.put(p,new VoxelPlant.Part(p,s,b.role(),~joined&63));});
        var box=new VoxelPlant.Bounds(new BlockPos(-width,0,-width),new BlockPos(width,2*width,width));
        var g=EngineBanks.read(new VoxelPlant.Snapshot(VoxelPlant.Phase.FORMED,c,FAMILY,Map.copyOf(parts),box,Set.of()));
        if(!g.ready())throw new IllegalStateException("Incomplete engine specimen");
        return new Layout(Map.copyOf(raw),Map.copyOf(baked),EngineBanks.pose(g,c),g.axis(),large,g.teeth(),g.perWindow(),g.bank().size());
    }
    private EngineHallLayout(){}
}
