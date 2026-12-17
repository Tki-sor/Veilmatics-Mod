package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/// Two physical examples, measured from the actual core. The workshop proof
/// builds these very same cells; the science screen never fills a missing one.
public final class CondenserLayouts {
    private CondenserLayouts() {}
    public static Map<BlockPos,BlockState> cells(boolean raised) {
        var cells=new LinkedHashMap<BlockPos,BlockState>();
        var frame=PLANT_FRAME.get().defaultBlockState();
        var fin=CONDENSER_FINS.get().defaultBlockState();
        cells.put(new BlockPos(-1,0,0),CONDENSER_RECEIVER.get().defaultBlockState().setValue(SteamCondenserBlock.Neck.FACING,WEST));
        cells.put(BlockPos.ZERO,CONDENSER_CORE.get().defaultBlockState());
        cells.put(new BlockPos(0,1,0),fin);
        cells.put(new BlockPos(0,2,0),frame);
        cells.put(new BlockPos(1,0,0),frame);
        cells.put(new BlockPos(1,0,1),frame);
        cells.put(new BlockPos(1,0,2),frame);
        cells.put(new BlockPos(0,0,1),CONDENSER_DRAIN.get().defaultBlockState().setValue(SteamCondenserBlock.Neck.FACING,SOUTH));
        if (raised) {
            for (int y=0;y<=4;y++) cells.put(new BlockPos(2,y,0),frame);
            cells.put(new BlockPos(3,4,0),fin);
            cells.put(new BlockPos(2,4,-1),fin);
            cells.put(new BlockPos(2,4,-2),frame);
        }
        return Collections.unmodifiableMap(cells);
    }
}
