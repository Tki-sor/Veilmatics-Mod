package io.github.tki_sor.veilmatics.server;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// A buildable, open cutaway. There is no prefab lookup in the live gearbox.
/// Both the cutaway and a running factory derive rotations from the same tooth contacts.
public record GearWorkshopLayout(Map<BlockPos, BlockState> cells, int[] wheels, boolean upstairs) {
    public static GearWorkshopLayout shop(boolean upstairs){
        var raw=new LinkedHashMap<BlockPos,BlockState>();
        var base=BlockPos.ZERO;var lower=base.east(2);var upper=lower.above(2).south(2);
        raw.put(base,port(GEARBOX_INLET.get(),Direction.WEST));
        raw.put(base.above(),PINION_WHEEL.get().defaultBlockState());
        raw.put(base.east(),PLANT_FRAME.get().defaultBlockState());raw.put(lower,port(GEARBOX_TAKEOFF.get(),Direction.NORTH));
        raw.put(lower.above(),BULL_WHEEL.get().defaultBlockState());
        if(upstairs){
            raw.put(lower.above(2),LINE_SHAFT_POST.get().defaultBlockState());raw.put(lower.above(3),BULL_WHEEL.get().defaultBlockState());
            raw.put(lower.above(2).south(),PLANT_FRAME.get().defaultBlockState());raw.put(upper,port(GEARBOX_TAKEOFF.get(),Direction.SOUTH));
            raw.put(upper.above(),PINION_WHEEL.get().defaultBlockState());
        }
        var baked=new LinkedHashMap<BlockPos,BlockState>();var parts=new LinkedHashMap<BlockPos,VoxelPlant.Part>();
        raw.forEach((p,state)->{
            int joins=0;for(var d:Direction.values())if(VoxelPlantBlock.structuralJoint(state,d,raw.get(p.relative(d))))joins|=1<<d.get3DDataValue();
            var block=(VoxelPlantBlock)state.getBlock();
            baked.put(p,block.formSurface(VoxelPlantBlock.shell(state,true,joins),p,raw::get));
            parts.put(p,new VoxelPlant.Part(p,state,block.role(),63 & ~joins));
        });
        var sketch=new VoxelPlant.Snapshot(VoxelPlant.Phase.FORMED,base,GearTrain.FAMILY,Map.copyOf(parts),
            new VoxelPlant.Bounds(base,upstairs?new BlockPos(2,3,2):new BlockPos(2,1,0)),Set.of());
        var train=GearTrain.inspect(sketch);
        if(!train.runs())throw new IllegalStateException("Unmeshable display: "+train.fault());
        return new GearWorkshopLayout(Map.copyOf(baked),GearTrain.pose(train,base),upstairs);
    }
    private static BlockState port(Block b,Direction face){return b.defaultBlockState().setValue(GearCaseBlock.Port.FACING,face);}
}
