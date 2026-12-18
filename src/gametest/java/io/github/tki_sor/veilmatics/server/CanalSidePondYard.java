package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.PLANT_FRAME;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.VESSEL_CHAMBER;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.VESSEL_GLASS;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.VESSEL_PORT;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.WATERWORKS_CORE;

/// A real, initially empty side pond for the one-bay hydraulic lift. The
/// north and west inner corners stay open to both inspection and structure
/// separation. The two necks are one block below all liquid-bearing cells;
/// this installation has no trapped lower water and no pump or creative fill.
final class CanalSidePondYard {
    private CanalSidePondYard() {}

    record Rig(BlockPos core, BlockPos inlet, BlockPos outlet, BlockPos window) {
        int water(ServerLevel level) {
            return level.getBlockEntity(core) instanceof WaterworksEntity store ? store.volume() : -1;
        }

        int available(ServerLevel level) {
            var mouth = WaterworksEntity.tap(level, outlet, Direction.NORTH);
            return mouth == null ? 0 : mouth.available();
        }
    }

    static Rig install(ServerLevel level, BlockPos p) {
        var input = p.offset(2, 1, 0);
        var output = p.offset(0, 1, 2);
        // Do not bridge (2,1,1) or (1,1,2) to the lift's common frame.
        // The physical support route skirts the yard on its east / south sides.
        for (var off : List.of(
                new BlockPos(3, 1, 0), new BlockPos(3, 1, 1), new BlockPos(3, 1, 2),
                new BlockPos(3, 1, 3), new BlockPos(2, 1, 3), new BlockPos(1, 1, 3), new BlockPos(0, 1, 3))) {
            level.setBlockAndUpdate(p.offset(off), PLANT_FRAME.get().defaultBlockState());
        }
        var port = VESSEL_PORT.get().defaultBlockState();
        level.setBlockAndUpdate(input, port.setValue(WaterworksBlock.Port.FACING, Direction.WEST)
                .setValue(WaterworksBlock.Port.OUTLET, false));
        level.setBlockAndUpdate(output, port.setValue(WaterworksBlock.Port.FACING, Direction.NORTH)
                .setValue(WaterworksBlock.Port.OUTLET, true));
        var core = p.offset(3, 2, 3);
        level.setBlockAndUpdate(core, WATERWORKS_CORE.get().defaultBlockState());
        for (var at : List.of(p.offset(2, 2, 3), p.offset(3, 2, 2))) {
            level.setBlockAndUpdate(at, VESSEL_CHAMBER.get().defaultBlockState());
        }
        var sight = p.offset(2, 2, 4);
        level.setBlockAndUpdate(sight, VESSEL_GLASS.get().defaultBlockState());
        VoxelPlant.refresh(level, core);
        return new Rig(core, input, output, sight);
    }
}
