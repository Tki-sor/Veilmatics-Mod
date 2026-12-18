package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Only the locations swept by the actual float matter. The corner in an
/// L-shaped well is not a reserved box, and an unfinished line of rails is
/// not a complete machine. The survey works in the post-rotation coordinates.
final class LockTravelEnvelope{
    static List<BlockPos> stations(List<BlockPos> controls,Function<BlockPos,@Nullable BlockState> proposed){
        if(controls.isEmpty())return List.of();
        var cells=new ArrayList<BlockPos>();
        for(var control:controls){
            var shape=VoxelPlant.preview(control,at->{var block=proposed.apply(at);return block==null?Blocks.AIR.defaultBlockState():block;});
            var trip=LockCourses.find(shape);if(trip==null)continue;
            for(var cell:trip.floor())for(int tier=0;tier<=trip.rise();tier++)cells.add(cell.above(tier));
        }return List.copyOf(cells);
    }
    static ModuleDrawing.@Nullable Refused first(ServerLevel l,List<BlockPos> cells,Function<BlockPos,@Nullable BlockState> proposed){
        for(var at:cells){
            if(!l.isInWorldBounds(at)||!l.hasChunkAt(at))return new ModuleDrawing.Refused(ModuleIssue.UNLOADED,at);
            var plan=proposed.apply(at);
            if(plan!=null&&!plan.isAir()||!l.getBlockState(at).isAir())return new ModuleDrawing.Refused(ModuleIssue.LIFT_ROOM,at);
        }return null;
    }
    private LockTravelEnvelope(){}
}
