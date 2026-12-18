package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/// Two buildable roof apertures with very different profiles.
public final class LunariumLayouts {
    private LunariumLayouts(){}
    public static final BlockPos ENGRAVE_LOWER=new BlockPos(1,0,1), ENGRAVE_UPPER=new BlockPos(3,2,3);
    public static Map<BlockPos,BlockState> engraving(boolean extended){
        var cells=new LinkedHashMap<BlockPos,BlockState>();
        var lattice=PLANT_FRAME.get().defaultBlockState();
        cells.put(BlockPos.ZERO,LUNARIUM.get().defaultBlockState());
        cells.put(new BlockPos(0,1,1),lattice);
        cells.put(new BlockPos(0,2,1),LUNAR_APERTURE.get().defaultBlockState());
        cells.put(new BlockPos(2,0,2),lattice);
        engravingRig(cells,ENGRAVE_LOWER,SOUTH,EAST);
        if(extended){
            for(var brace:List.of(new BlockPos(2,1,2),new BlockPos(2,2,2),new BlockPos(2,3,2),
                    new BlockPos(2,4,2),new BlockPos(4,2,4)))cells.put(brace,lattice);
            engravingRig(cells,ENGRAVE_UPPER,EAST,SOUTH);
        }
        return Collections.unmodifiableMap(cells);
    }
    /// The lower optics fold up, east and up again, clearing the aisle.
    /// The high workbench can still use its own differently aimed direct poles.
    public static Map<BlockPos,BlockState> foldedEngraving(boolean high){
        var cells=new LinkedHashMap<>(engraving(high));
        cells.put(new BlockPos(2,0,1),relay(WEST,UP));
        cells.put(new BlockPos(2,1,1),relay(DOWN,EAST));
        cells.put(new BlockPos(3,1,1),relay(WEST,UP));
        cells.put(new BlockPos(3,2,1),RESONANT_EMITTER.get().defaultBlockState().setValue(ResonantEtchBlock.FACING,DOWN));
        return Collections.unmodifiableMap(cells);
    }
    static BlockState relay(Direction exit,Direction entry){
        return RESONANT_RELAY.get().defaultBlockState().setValue(ResonantEtchBlock.FACING,exit).setValue(ResonantEtchBlock.INPUT,entry);
    }

    private static void engravingRig(Map<BlockPos,BlockState> cells,BlockPos at,Direction out,Direction aimed){
        cells.put(at,RESONANT_ENGRAVER.get().defaultBlockState().setValue(ResonantEtchBlock.FACING,out));
        for(var side:List.of(aimed,aimed.getOpposite()))cells.put(at.relative(side),
                RESONANT_EMITTER.get().defaultBlockState().setValue(ResonantEtchBlock.FACING,side.getOpposite()));
    }
    public static Map<BlockPos,BlockState> cells(boolean wide){return cells(wide,false);}
    public static Map<BlockPos,BlockState> cells(boolean wide,boolean bank){return cells(wide,bank,false);}
    public static Map<BlockPos,BlockState> cells(boolean wide,boolean bank,boolean forging) {return cells(wide,bank,forging,false);}
    public static Map<BlockPos,BlockState> cells(boolean wide,boolean bank,boolean forging,boolean electrical){return cells(wide,bank,forging,electrical,false);}
    public static Map<BlockPos,BlockState> cells(boolean wide,boolean bank,boolean forging,boolean electrical,boolean heating) {
        var cells=new LinkedHashMap<BlockPos,BlockState>();
        var steel=PLANT_FRAME.get().defaultBlockState();
        var skylight=LUNAR_APERTURE.get().defaultBlockState();
        cells.put(BlockPos.ZERO,LUNARIUM.get().defaultBlockState());
        cells.put(BlockPos.ZERO.north(),LUNAR_DISCHARGE.get().defaultBlockState().setValue(LunariumPart.Socket.FACING,NORTH));
        cells.put(BlockPos.ZERO.west(),LUNAR_FEED.get().defaultBlockState().setValue(LunariumPart.Socket.FACING,WEST));
        cells.put(new BlockPos(0,0,1),steel);
        cells.put(new BlockPos(1,0,1),steel);
        cells.put(new BlockPos(1,1,1),steel);
        cells.put(new BlockPos(1,2,1),skylight);
        if(wide) {
            cells.put(new BlockPos(2,0,1),steel);
            cells.put(new BlockPos(3,0,1),steel);
            cells.put(new BlockPos(3,0,2),steel);
            for(int y=1;y<=3;y++)cells.put(new BlockPos(3,y,2),steel);
            cells.put(new BlockPos(3,4,2),skylight);
            cells.put(new BlockPos(3,2,3),steel);
            cells.put(new BlockPos(3,3,3),skylight);
        }
        if(bank)cells.put(new BlockPos(0,1,1),LUNAR_BANK.get().defaultBlockState());
        if(forging)cells.put(new BlockPos(2,0,0),LUNAR_TEMPER.get().defaultBlockState().setValue(LunarTemperBlock.FACING,NORTH));
        if(forging)cells.put(new BlockPos(2,0,1),steel);
        if(electrical){
            cells.put(new BlockPos(2,0,1),steel);
            cells.put(new BlockPos(2,0,0),LUNAR_GRID_TAP.get().defaultBlockState().setValue(LunarGridTapBlock.FACING,NORTH));
            if(wide)cells.put(new BlockPos(3,1,3),LUNAR_GRID_TAP.get().defaultBlockState().setValue(LunarGridTapBlock.FACING,SOUTH));
        }
        if(heating)cells.put(BlockPos.ZERO.west(),LUNAR_HEAT_RECEIVER.get().defaultBlockState().setValue(LunarHeatReceiverBlock.FACING,WEST));
        return Collections.unmodifiableMap(cells);
    }
}
