package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/// Two buildable roof apertures with very different profiles.
public final class LunariumLayouts {
    private LunariumLayouts(){}
    public static Map<BlockPos,BlockState> cells(boolean wide){return cells(wide,false);}
    public static Map<BlockPos,BlockState> cells(boolean wide,boolean bank) {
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
        return Collections.unmodifiableMap(cells);
    }
}
