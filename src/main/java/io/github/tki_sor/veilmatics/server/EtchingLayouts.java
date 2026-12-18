package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Collections;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/// Actual, reproducible blueprints. Both preserve a crosswise open aisle.
public final class EtchingLayouts {
    private EtchingLayouts() {}
    private static BlockState port(Block b,Direction d){return b.defaultBlockState().setValue(EtchingPart.Port.FACING,d);}
    public static Map<BlockPos,BlockState> cells(boolean wide){
        var cells=new LinkedHashMap<BlockPos,BlockState>();var p=BlockPos.ZERO;
        var frame=PLANT_FRAME.get().defaultBlockState();var vat=ETCHING_BATH.get().defaultBlockState();
        cells.put(p,ETCHING_HALL.get().defaultBlockState());
        cells.put(p.south(),vat);cells.put(p.south(2),port(ETCHING_ELECTRODE.get(),SOUTH));
        cells.put(p.west(),port(ETCHING_STOCK.get(),WEST));cells.put(p.east(),port(ETCHING_CRYSTAL.get(),EAST));
        cells.put(p.offset(1,0,1),port(ETCHING_GRAINS.get(),EAST));cells.put(p.offset(-1,0,1),port(ETCHING_RINSE.get(),WEST));
        cells.put(p.above(),frame);cells.put(p.above(2),frame);cells.put(p.offset(0,2,1),frame);
        if(wide){
            for(int x=0;x<=2;x++)cells.put(p.offset(x,0,-1),frame);
            cells.put(p.offset(3,0,-1),vat);
            cells.put(p.offset(3,0,-2),port(ETCHING_ELECTRODE.get(),NORTH));
            for(int y=1;y<=4;y++)cells.put(p.offset(3,y,-1),frame);
            for(int x=1;x<=2;x++)cells.put(p.offset(x,4,-1),frame);
            cells.put(p.offset(1,4,0),frame);
        }
        return Collections.unmodifiableMap(cells);
    }

    public static Map<BlockPos,BlockState> reclaim(){
        var cells=new LinkedHashMap<>(cells(true));
        cells.put(new BlockPos(0,-1,1),port(ETCHING_SETTLER.get(),Direction.SOUTH));
        return Collections.unmodifiableMap(cells);
    }

    public static Map<BlockPos,BlockState> lamination(){
        var cells=new LinkedHashMap<>(cells(true));
        var p=BlockPos.ZERO;
        cells.put(p.offset(3,0,-1),ETCHING_PLATEN.get().defaultBlockState());
        cells.put(p.offset(3,0,-2),port(ETCHING_LAMINATOR.get(),NORTH));
        cells.put(p.offset(3,0,0),port(ETCHING_STOCK.get(),WEST));
        cells.put(p.offset(2,0,-2),port(ETCHING_BOARD_GATE.get(),NORTH));
        return Collections.unmodifiableMap(cells);
    }

    public static final java.util.List<BlockPos> INTERNAL_WAY=java.util.List.of(new BlockPos(0,1,1),
            new BlockPos(1,1,1),new BlockPos(2,1,1),new BlockPos(3,1,1),new BlockPos(3,1,0),new BlockPos(3,1,-1));
    static BlockState track(Direction in,Direction out){
        return ETCHING_TRANSFER.get().defaultBlockState().setValue(EtchLinkBlock.INPUT,in)
                .setValue(EtchLinkBlock.FACING,out);
    }

    /// Feed the dry table from above through six actual passages. Leave the
    /// ordinary wet outlet empty so the viewer can see the side access aisle.
    public static Map<BlockPos,BlockState> interstage(){
        var cells=new LinkedHashMap<>(lamination());
        cells.remove(new BlockPos(1,0,0));
        var fits=java.util.List.of(track(DOWN,EAST),track(WEST,EAST),track(WEST,EAST),track(WEST,NORTH),
                track(SOUTH,NORTH),track(SOUTH,DOWN));
        for(int i=0;i<fits.size();i++)cells.put(INTERNAL_WAY.get(i),fits.get(i));
        return Collections.unmodifiableMap(cells);
    }

    public static final BlockPos FORK=new BlockPos(2,1,1);
    public static final java.util.List<BlockPos> UPPER_WAY=java.util.List.of(new BlockPos(2,2,1),new BlockPos(2,2,0));
    /// Same original stage with a real raised dry table and a separately powered head.
    public static Map<BlockPos,BlockState> forked(){
        var cells=new LinkedHashMap<>(interstage());
        cells.put(FORK,ETCHING_DIVERTER.get().defaultBlockState().setValue(EtchDiverter.FORK,EtchDiverter.Fork.EAST_UP));
        cells.put(UPPER_WAY.get(0),track(DOWN,NORTH));
        cells.put(UPPER_WAY.get(1),track(SOUTH,WEST));
        cells.put(new BlockPos(1,2,0),ETCHING_PLATEN.get().defaultBlockState());
        cells.put(new BlockPos(1,3,0),port(ETCHING_LAMINATOR.get(),UP));
        cells.remove(new BlockPos(1,4,0));
        return Collections.unmodifiableMap(cells);
    }

    public static final BlockPos TOP_CHUTE=new BlockPos(2,3,1);
    /// The same off-center floor plan now reaches a third press one floor up.
    public static Map<BlockPos,BlockState> network(){
        var cells=new LinkedHashMap<>(forked());
        cells.put(UPPER_WAY.getFirst(),ETCHING_DIVERTER.get().defaultBlockState()
                .setValue(EtchDiverter.FORK,EtchDiverter.Fork.UP_NORTH));
        cells.put(TOP_CHUTE,track(DOWN,EAST));
        cells.put(new BlockPos(3,3,1),ETCHING_PLATEN.get().defaultBlockState());
        cells.put(new BlockPos(3,3,2),port(ETCHING_LAMINATOR.get(),SOUTH));
        return Collections.unmodifiableMap(cells);
    }

    public static final BlockPos LOWER_BOARD_GATE=new BlockPos(4,0,-1);
    public static final BlockPos UPPER_BOARD_GATE=new BlockPos(0,2,0);
    /// Each physically attached outlet serves its own press; the previously
    /// detached shared gate has been removed so an empty other belt cannot help.
    public static Map<BlockPos,BlockState> isolatedBoardGates(){
        var cells=new LinkedHashMap<>(forked());
        cells.remove(new BlockPos(2,0,-2));
        cells.put(LOWER_BOARD_GATE,port(ETCHING_BOARD_GATE.get(),EAST));
        cells.put(UPPER_BOARD_GATE,port(ETCHING_BOARD_GATE.get(),WEST));
        return Collections.unmodifiableMap(cells);
    }

    public static final BlockPos ROUTED_CRYSTAL_GATE=new BlockPos(1,2,0);
    /// Keep the lower dry line or physically send the same upstream crystal
    /// out through a separately mounted gate for another machine.
    public static Map<BlockPos,BlockState> exportOrPress(){
        var cells=new LinkedHashMap<>(forked());
        cells.put(ROUTED_CRYSTAL_GATE,port(ETCHING_CRYSTAL.get(),WEST));
        cells.remove(new BlockPos(1,3,0));
        cells.remove(new BlockPos(0,2,0));
        cells.remove(new BlockPos(0,1,0));
        return Collections.unmodifiableMap(cells);
    }

    /// Map the identical occupied cells into an isolated preview. The world
    /// and drawing code share the ordinary joint and surface predicates.
    public static Map<BlockPos,BlockState> formed(Map<BlockPos,BlockState> cells){
        var result=new LinkedHashMap<BlockPos,BlockState>();
        cells.forEach((p,state)->{
            int joined=0;
            for(var dir:Direction.values())
                if(VoxelPlantBlock.structuralJoint(state,dir,cells.get(p.relative(dir))))joined|=1<<dir.get3DDataValue();
            var s=VoxelPlantBlock.shell(state,true,joined);
            result.put(p,((VoxelPlantBlock)s.getBlock()).formSurface(s,p,cells::get));
        });
        return Collections.unmodifiableMap(result);
    }
}
