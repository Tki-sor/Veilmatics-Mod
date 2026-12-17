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
    static final List<Piece> PIPING=piping();
    private static List<Piece> piping(){
        var cells=new LinkedHashMap<BlockPos,Block>(); var a=BlockPos.ZERO;
        cells.put(a,PRECISION_WORKS.get());cells.put(a.east(),PIPE_VISE.get());cells.put(a.east(2),BORING_SLIDE.get());
        for(var p:new BlockPos[]{a.north(),a.north().above(),a.north().above().east(),a.north().above().east(2),a.north().east(2)})cells.put(p,PLANT_FRAME.get());
        return shell(cells);
    }
    static final List<BlockPos> FOLDED_PATH=List.of(new BlockPos(1,0,1),new BlockPos(2,0,1),
            new BlockPos(2,1,1),new BlockPos(2,2,1),new BlockPos(2,2,2));
    static final List<Piece> FOLDED=folded();
    private static List<Piece> folded(){
        var cells=new LinkedHashMap<BlockPos,Block>();var p=FOLDED_PATH;
        cells.put(new BlockPos(1,0,0),PRECISION_WORKS.get());cells.put(new BlockPos(0,0,1),PROFILE_SPINDLE.get());
        cells.put(new BlockPos(1,0,2),WORKHOLDING_BED.get());cells.put(new BlockPos(3,2,2),ROTARY_FIXTURE.get());
        for(var q:new int[][]{{1,1,0},{1,2,0},{2,2,0}})cells.put(new BlockPos(q[0],q[1],q[2]),PLANT_FRAME.get());
        for(int i=0;i<p.size();i++)cells.put(p.get(i),i==1||i==3?TRAVERSE_INDEX.get():TRAVERSE_WAY.get());
        return shell(cells).stream().map(piece->{
            var axis=piece.pos().equals(p.get(2))?Direction.Axis.Y:piece.pos().equals(p.get(4))?Direction.Axis.Z:null;
            return axis==null?piece:new Piece(piece.pos(),piece.state().setValue(io.github.tki_sor.veilmatics.server.TraverseWayBlock.AXIS,axis));
        }).toList();
    }
    static List<Piece> view(String part){return part.equals("pipe_vise")?PIPING: part.equals("traverse_way")?TRAVERSE:part.equals("rotary_fixture")?ROTARY:part.equals("profile_spindle")?MILLED:part.equals("machining_drive")||part.equals("machining_port")?EQUIPPED:ARCH;}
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
