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
    static final List<Piece> PORTAL=portal();
    private static List<Piece> portal(){
        var m=new LinkedHashMap<BlockPos,Block>();var d=new BlockPos(0,2,0);
        for(int x:new int[]{0,4})for(int z=0;z<3;z++)m.put(d.offset(x,-1,z),TRAVERSE_WAY.get());
        m.put(d.west().south(2).below(),PORTAL_LANDING.get());
        m.put(d,PORTAL_HEADSTOCK.get());m.put(d.above(),PROFILE_SPINDLE.get());
        for(int x=1;x<=4;x++)m.put(d.east(x),PORTAL_SPAR.get());
        m.put(d.below(2),PRECISION_WORKS.get());m.put(d.below(2).south(),PLANT_FRAME.get());
        m.put(d.below(2).east().south(),WORKHOLDING_BED.get());m.put(d.below(2).east(4).south(2),PLANT_FRAME.get());
        m.put(d.below(2).east(3).south(2),ROTARY_FIXTURE.get());
        return shell(m).stream().map(piece->{var s=piece.state();
            if(s.is(PORTAL_LANDING.get()))s=s.setValue(io.github.tki_sor.veilmatics.server.PortalLandingBlock.FACING,Direction.WEST);
            if(s.is(TRAVERSE_WAY.get()))s=s.setValue(io.github.tki_sor.veilmatics.server.TraverseWayBlock.AXIS,Direction.Axis.Z);
            if(s.getBlock() instanceof io.github.tki_sor.veilmatics.server.PortalMillBlock)s=s.setValue(io.github.tki_sor.veilmatics.server.PortalMillBlock.FACING,Direction.EAST);
            return new Piece(piece.pos(),s);
        }).toList();
    }
    // A legal two-ended workholding example, not a fixed machine template.
    static final List<Piece> STEPPED=steppedFloor();
    private static List<Piece> steppedFloor(){
        var m=new LinkedHashMap<BlockPos,Block>();var p=new BlockPos(0,4,0);var top=p.below(2);
        m.put(p,PORTAL_HEADSTOCK.get());m.put(p.above(),BORING_SLIDE.get());
        m.put(p.above(2),QUILL_STAGE.get());m.put(p.above(3),QUILL_STAGE.get());
        m.put(top,PRECISION_WORKS.get());m.put(top.south(),PLANT_FRAME.get());m.put(top.south().east(),WORKHOLDING_BED.get());
        for(int i=0;i<=2;i++)m.put(top.south(3).below(i),PLANT_FRAME.get());
        m.put(top.south(3).below(2).east(),WORKHOLDING_BED.get());
        for(int x=1;x<=2;x++)m.put(p.east(x),PORTAL_SPAR.get());
        for(int x:new int[]{0,2})for(int z=0;z<=3;z++)m.put(p.east(x).south(z).below(),TRAVERSE_WAY.get());
        return shell(m).stream().map(piece->{var a=piece.state();
            if(a.is(TRAVERSE_WAY.get()))a=a.setValue(io.github.tki_sor.veilmatics.server.TraverseWayBlock.AXIS,Direction.Axis.Z);
            if(a.getBlock() instanceof io.github.tki_sor.veilmatics.server.PortalMillBlock)a=a.setValue(io.github.tki_sor.veilmatics.server.PortalMillBlock.FACING,Direction.EAST);
            return new Piece(piece.pos(),a);}).toList();
    }
    // One possible bent pattern. Every displayed guide is inside its real rails.
    static final List<Piece> DRILL_GRID=drillPlate();
    static List<Piece> drillPlate(){
        var m=new LinkedHashMap<BlockPos,Block>();var p=new BlockPos(0,2,0);var bed=p.east().below(2);
        m.put(p,PORTAL_HEADSTOCK.get());m.put(p.above(),BORING_SLIDE.get());m.put(p.below(2),PRECISION_WORKS.get());
        m.put(bed,WORKHOLDING_BED.get());m.put(bed.south(),DRILL_JIG.get());m.put(bed.south(2),DRILL_JIG.get());m.put(bed.south(2).east(),DRILL_JIG.get());
        for(int x=1;x<=3;x++)m.put(p.east(x),PORTAL_SPAR.get());
        for(int x:new int[]{0,3})for(int z=0;z<=3;z++)m.put(p.east(x).south(z).below(),TRAVERSE_WAY.get());
        return shell(m).stream().map(piece->{var s=piece.state();
            if(s.is(TRAVERSE_WAY.get()))s=s.setValue(io.github.tki_sor.veilmatics.server.TraverseWayBlock.AXIS,Direction.Axis.Z);
            if(s.getBlock() instanceof io.github.tki_sor.veilmatics.server.PortalMillBlock)s=s.setValue(io.github.tki_sor.veilmatics.server.PortalMillBlock.FACING,Direction.EAST);
            return new Piece(piece.pos(),s);}).toList();
    }
    static final List<Piece> SHARED_TOOL=loanerBays();
    private static List<Piece> loanerBays(){
        var cells=new LinkedHashMap<BlockPos,Block>();var p=new BlockPos(0,2,0);
        for(boolean right:new boolean[]{false,true}){
            var a=right?p.east(8).south(2):p;var side=right?Direction.WEST:Direction.EAST;
            var along=side.getClockWise();cells.put(a,PORTAL_HEADSTOCK.get());cells.put(a.above(),TOOL_EXCHANGE.get());
            for(int i=1;i<=2;i++)cells.put(a.relative(side,i),PORTAL_SPAR.get());
            for(int x:new int[]{0,2})for(int z=0;z<2;z++)cells.put(a.relative(side,x).relative(along,z).below(),TRAVERSE_WAY.get());
            cells.put(a.relative(side,3).relative(along).below(),TOOL_EXCHANGE.get());cells.put(a.below(2),PRECISION_WORKS.get());
            cells.put(a.below(2).relative(along),PLANT_FRAME.get());cells.put(a.below(2).relative(side).relative(along),WORKHOLDING_BED.get());
        }
        var pair=new ArrayList<>(shell(cells).stream().map(piece->{
            var st=piece.state();
            if(st.is(TRAVERSE_WAY.get()))st=st.setValue(io.github.tki_sor.veilmatics.server.TraverseWayBlock.AXIS,Direction.Axis.Z);
            if(st.getBlock() instanceof io.github.tki_sor.veilmatics.server.PortalMillBlock)
                st=st.setValue(io.github.tki_sor.veilmatics.server.PortalMillBlock.FACING,piece.pos().getZ()==2?Direction.WEST:Direction.EAST);
            return new Piece(piece.pos(),st);
        }).toList());
        pair.add(new Piece(p.east(4).south().below(),WORKS_CRATE.get().defaultBlockState()));
        return List.copyOf(pair);
    }
    static final List<Piece> LONG_STOCK=longStock();
    private static List<Piece> longStock(){
        var m=new LinkedHashMap<BlockPos,Block>();var p=new BlockPos(0,2,0);
        m.put(p.below(2),PRECISION_WORKS.get());m.put(p.below(2).east(),WORKHOLDING_BED.get());
        m.put(p.below(2).south(3),PLANT_FRAME.get());m.put(p.below(2).east().south(3),BEAM_STEADY.get());
        m.put(p,PORTAL_HEADSTOCK.get());m.put(p.above(),PROFILE_SPINDLE.get());
        for(int x=1;x<=2;x++)m.put(p.east(x),PORTAL_SPAR.get());
        for(int x:new int[]{0,2})for(int z=0;z<=3;z++)m.put(p.east(x).south(z).below(),TRAVERSE_WAY.get());
        return shell(m).stream().map(piece->{var a=piece.state();
            if(a.is(TRAVERSE_WAY.get()))a=a.setValue(io.github.tki_sor.veilmatics.server.TraverseWayBlock.AXIS,Direction.Axis.Z);
            if(a.getBlock() instanceof io.github.tki_sor.veilmatics.server.PortalMillBlock)a=a.setValue(io.github.tki_sor.veilmatics.server.PortalMillBlock.FACING,Direction.EAST);
            if(a.is(BEAM_STEADY.get()))a=a.setValue(io.github.tki_sor.veilmatics.server.BeamSteadyBlock.FACING,Direction.NORTH);
            return new Piece(piece.pos(),a);}).toList();
    }
    static final List<Piece> INDEXED=indexed();
    private static List<Piece> indexed(){
        var m=new LinkedHashMap<BlockPos,Block>();var p=new BlockPos(0,2,0);var spindle=p.above();
        m.put(p.below(2),PRECISION_WORKS.get());m.put(p.below(2).south(),PLANT_FRAME.get());
        m.put(p.below(2).south().east(),WORKHOLDING_BED.get());m.put(p,PORTAL_HEADSTOCK.get());
        m.put(spindle,SPINDLE_TURRET.get());m.put(spindle.north(),BORING_SLIDE.get());m.put(spindle.south(),PROFILE_SPINDLE.get());
        for(int n=1;n<=2;n++)m.put(p.east(n),PORTAL_SPAR.get());
        for(int n:new int[]{0,2})for(int z=0;z<2;z++)m.put(p.east(n).south(z).below(),TRAVERSE_WAY.get());
        return shell(m).stream().map(piece->{var a=piece.state();
            if(a.is(TRAVERSE_WAY.get()))a=a.setValue(io.github.tki_sor.veilmatics.server.TraverseWayBlock.AXIS,Direction.Axis.Z);
            if(a.getBlock() instanceof io.github.tki_sor.veilmatics.server.PortalMillBlock)a=a.setValue(io.github.tki_sor.veilmatics.server.PortalMillBlock.FACING,Direction.EAST);
            return new Piece(piece.pos(),a);
        }).toList();
    }
    static final List<Piece> TANDEM=tandem();
    private static List<Piece> tandem(){
        var cells=new LinkedHashMap<BlockPos,Block>();var left=new BlockPos(0,2,0);var right=left.east(6).south(2);
        cells.put(left.below(2),PRECISION_WORKS.get());
        for(int z=0;z<=3;z++){
            if(z<3)cells.put(left.below().south(z),TRAVERSE_WAY.get());
            cells.put(left.east(2).below().south(z),z<3?TWIN_RUNWAY.get():TRAVERSE_WAY.get());
            cells.put(left.east(6).below().south(z),TRAVERSE_WAY.get());
        }
        cells.put(left,PORTAL_HEADSTOCK.get());cells.put(right,PORTAL_HEADSTOCK.get());
        cells.put(left.above(),BORING_SLIDE.get());cells.put(right.above(),PROFILE_SPINDLE.get());
        for(int x=1;x<=2;x++)cells.put(left.east(x),PORTAL_SPAR.get());
        for(int x=1;x<=4;x++)cells.put(right.west(x),PORTAL_SPAR.get());
        for(int x=0;x<=5;x++)cells.put(left.below(2).east(x).south(),x==1?WORKHOLDING_BED.get():x==4?ROTARY_FIXTURE.get():PLANT_FRAME.get());
        return shell(cells).stream().map(piece->{
            var s=piece.state();
            if(s.is(TRAVERSE_WAY.get()))s=s.setValue(io.github.tki_sor.veilmatics.server.TraverseWayBlock.AXIS,Direction.Axis.Z);
            if(s.getBlock() instanceof io.github.tki_sor.veilmatics.server.PortalMillBlock)
                s=s.setValue(io.github.tki_sor.veilmatics.server.PortalMillBlock.FACING,piece.pos().getZ()==2?Direction.WEST:Direction.EAST);
            return new Piece(piece.pos(),s);
        }).toList();
    }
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
