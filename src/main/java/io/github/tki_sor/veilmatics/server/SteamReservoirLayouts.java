package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/// Same crooked pressure hall the workshop test rebuilds around its live core.
/// The tall frame hangs over an actual access path, not a hollow fake casing.
public final class SteamReservoirLayouts {
    private SteamReservoirLayouts() {}
    public static Map<BlockPos,BlockState> cells(boolean raised) {
        var result=new LinkedHashMap<BlockPos,BlockState>();
        var frame=PLANT_FRAME.get().defaultBlockState();
        var pod=STEAM_VESSEL.get().defaultBlockState();
        result.put(BlockPos.ZERO,STEAM_RESERVOIR.get().defaultBlockState());
        result.put(BlockPos.ZERO.west(),STEAM_RECEIVER.get().defaultBlockState().setValue(SteamReservoirBlock.Port.FACING,WEST));
        result.put(BlockPos.ZERO.north(),STEAM_HEADER.get().defaultBlockState().setValue(SteamReservoirBlock.Port.FACING,NORTH));
        result.put(new BlockPos(0,0,1),frame);
        result.put(new BlockPos(1,0,1),frame);
        result.put(new BlockPos(1,1,1),pod);
        result.put(new BlockPos(1,2,1),frame);
        if (raised) {
            result.put(new BlockPos(2,0,1),frame);
            result.put(new BlockPos(3,0,1),frame);
            result.put(new BlockPos(3,0,2),frame);
            for (int y=1;y<=4;y++) result.put(new BlockPos(3,y,2),frame);
            result.put(new BlockPos(3,4,3),pod);
            result.put(new BlockPos(2,4,3),frame);
            result.put(new BlockPos(2,3,3),pod);
            result.put(new BlockPos(2,4,2),STEAM_HEADER.get().defaultBlockState().setValue(SteamReservoirBlock.Port.FACING,UP));
        }
        return Collections.unmodifiableMap(result);
    }
}
