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
    static final List<Piece> ARCH=build(false,false,false), EQUIPPED=build(true,false,false), MILLED=build(false,true,false), ROTARY=build(false,true,true);
    static List<Piece> view(String part){return part.equals("traverse_way")?TRAVERSE:part.equals("rotary_fixture")?ROTARY:part.equals("profile_spindle")?MILLED:part.equals("machining_drive")||part.equals("machining_port")?EQUIPPED:ARCH;}
    static final List<Piece> TRAVERSE=guided();
    static List<Piece> guided(){
        var cells=new LinkedHashMap<BlockPos,Block>(); var origin=BlockPos.ZERO;
        cells.put(origin,PRECISION_WORKS.get());cells.put(origin.above(),PLANT_FRAME.get());
        cells.put(origin.south(),PROFILE_SPINDLE.get());cells.put(origin.east(),WORKHOLDING_BED.get());
        cells.put(origin.east(3),ROTARY_FIXTURE.get());
        for(int x=1;x<=3;x++)cells.put(origin.east(x).south(),TRAVERSE_WAY.get());
        return shell(cells);
    }
    private static List<Piece> build(boolean equipped,boolean mill,boolean rotary){
        var cells=new LinkedHashMap<BlockPos,Block>();
        cells.put(BlockPos.ZERO,PRECISION_WORKS.get());
        cells.put(BlockPos.ZERO.east(),rotary?ROTARY_FIXTURE.get():WORKHOLDING_BED.get());
        cells.put(BlockPos.ZERO.east(2),mill?PROFILE_SPINDLE.get():BORING_SLIDE.get());
        for(var q:new int[][]{{0,0,1},{0,0,2},{0,1,2},{0,2,2},{1,2,2},{2,2,2},{2,1,2},{2,0,2},{2,0,1}})
            cells.put(new BlockPos(q[0],q[1],q[2]),PLANT_FRAME.get());
        if(equipped){
            // Fit the optional drive and material hatch into the same real
            // structure instead of showing their icons over an unrelated arch.
            cells.put(new BlockPos(2,0,1),MACHINING_DRIVE.get());
            cells.put(new BlockPos(0,0,1),MACHINING_PORT.get());
        }
        return shell(cells);
    }
    private static List<Piece> shell(Map<BlockPos,Block> cells){
        var pieces=new ArrayList<Piece>();
        for(var e:cells.entrySet()){
            var s=e.getValue().defaultBlockState().setValue(VoxelPlantBlock.FORMED,true);
            for(var d:Direction.values())s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),cells.containsKey(e.getKey().relative(d)));
            pieces.add(new Piece(e.getKey(),io.github.tki_sor.veilmatics.server.MillGantryFrame.dressed(s,"precision")));
        }
        return List.copyOf(pieces);
    }
    private PrecisionExhibit(){}
}
