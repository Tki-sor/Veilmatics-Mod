package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/// Two buildable specimens, not placement requirements. The live station knows only
/// the connected component roles and actual shaft/dock faces.
public final class AirStationLayout {
    public record Layout(Map<BlockPos,BlockState> raw,Map<BlockPos,BlockState> display,BlockPos drive,BlockPos dock,boolean hall){}
    public static Layout sample(boolean hall){
        var raw=new LinkedHashMap<BlockPos,BlockState>();var head=BlockPos.ZERO;raw.put(head,AIR_MANIFOLD.get().defaultBlockState());
        var drive=head.west(hall?2:1);var dock=head.south(hall?2:1);
        raw.put(drive,PISTON_COMPRESSOR.get().defaultBlockState().setValue(PneumaticBlock.Port.FACING,Direction.WEST));
        raw.put(dock,AIR_BOTTLE_DOCK.get().defaultBlockState().setValue(PneumaticBlock.Dock.FACING,Direction.EAST));
        var frame=PLANT_FRAME.get().defaultBlockState();var tank=AIR_RECEIVER.get().defaultBlockState();
        var expansion=AIR_EXPANDER.get().defaultBlockState().setValue(PneumaticBlock.Port.FACING,Direction.EAST);
        if(hall){
            raw.put(head.west(),frame);raw.put(head.south(),frame);raw.put(head.east(),frame);raw.put(head.north(),frame);
            raw.put(head.north().west(),frame);raw.put(head.north().east(),expansion);
            for(int i=0;i<3;i++)raw.put(head.east(2).above(i),tank);
            for(int i=0;i<5;i++)raw.put(head.north(2).west().above(i),tank);
        }else{
            raw.put(head.east(),tank);raw.put(head.east().above(),tank);raw.put(head.east().above(2),tank);raw.put(head.north(),expansion);
        }
        var baked=new LinkedHashMap<BlockPos,BlockState>();var parts=new LinkedHashMap<BlockPos,VoxelPlant.Part>();
        raw.forEach((pos,s)->{
            int joined=0;for(var face:Direction.values())if(VoxelPlantBlock.structuralJoint(s,face,raw.get(pos.relative(face))))joined|=1<<face.get3DDataValue();
            var b=(VoxelPlantBlock)s.getBlock();var visual=b.formSurface(VoxelPlantBlock.shell(s,true,joined),pos,raw::get);
            if(b instanceof PneumaticBlock.Receiver)visual=visual.setValue(PneumaticBlock.Receiver.BAND,2);
            baked.put(pos,visual);parts.put(pos,new VoxelPlant.Part(pos,s,b.role(),~joined&63));
        });
        var range=hall?2:1;var bounds=new VoxelPlant.Bounds(new BlockPos(-range,0,-range),new BlockPos(range,2*range,range));
        var shape=new VoxelPlant.Snapshot(VoxelPlant.Phase.FORMED,head,PneumaticBlock.FAMILY,Map.copyOf(parts),bounds,Set.of());
        if(!AIR_MANIFOLD.get().accepts(shape))throw new IllegalStateException("Unconnected airworks specimen");
        return new Layout(Map.copyOf(raw),Map.copyOf(baked),drive,dock,hall);
    }
    private AirStationLayout(){}
}
