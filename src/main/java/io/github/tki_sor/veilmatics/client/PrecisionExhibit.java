package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;

/// One legal arch for the research desk, not a recipe or a constraint on
/// in-world machines. Cache the actual joined block models at registry readiness.
final class PrecisionExhibit {
    record Piece(BlockPos pos,BlockState state){}
    static final List<Piece> ARCH=build();
    private static List<Piece> build(){
        var cells=new LinkedHashMap<BlockPos,Block>();
        cells.put(BlockPos.ZERO,PRECISION_WORKS.get());
        cells.put(BlockPos.ZERO.east(),WORKHOLDING_BED.get());
        cells.put(BlockPos.ZERO.east(2),BORING_SLIDE.get());
        for(var q:new int[][]{{0,0,1},{0,0,2},{0,1,2},{0,2,2},{1,2,2},{2,2,2},{2,1,2},{2,0,2},{2,0,1}})
            cells.put(new BlockPos(q[0],q[1],q[2]),PLANT_FRAME.get());
        var pieces=new ArrayList<Piece>();
        for(var e:cells.entrySet()){
            var s=e.getValue().defaultBlockState().setValue(VoxelPlantBlock.FORMED,true);
            for(var d:Direction.values())s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),cells.containsKey(e.getKey().relative(d)));
            pieces.add(new Piece(e.getKey(),s));
        }
        return List.copyOf(pieces);
    }
    private PrecisionExhibit(){}
}
