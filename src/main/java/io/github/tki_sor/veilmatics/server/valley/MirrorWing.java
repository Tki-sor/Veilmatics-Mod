package io.github.tki_sor.veilmatics.server.valley;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.server.AzimuthTileBlock;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.HeliostatBlock;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.WorkLampBlock;
import io.github.tki_sor.veilmatics.simulation.AzimuthWalk;
import io.github.tki_sor.veilmatics.simulation.SolarArc;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/// Sun court on the west side of the utility walk. Delivered as ordinary
/// buildable blocks: no permanent daytime, generated charge or free water.
public final class MirrorWing {
    private MirrorWing() {}

    /// Relative to the stamp shop floor, never to the edge of the solar site.
    /// The catchment extends our east pipe at (16,-1,22); a second motor can
    /// run north from the outgoing cable at (5,-1,13).
    public static void place(ServerLevel level, BlockPos base) {
        var well = base.offset(5, 1, 22);
        level.setBlockAndUpdate(well, SUNWELL.get().defaultBlockState());
        port(level, well, Role.WATER, Direction.DOWN);
        for (int h = 1; h < SolarArc.HEIGHT; h++)
            level.setBlockAndUpdate(well.above(h), SUN_RISER.get().defaultBlockState());
        level.setBlockAndUpdate(well.above(SolarArc.HEIGHT), SUN_CROWN.get().defaultBlockState());

        // Eight petals leave a service aisle around the tower and room to
        // experiment. Thirty-two clear plates reach the 8 kW bus at noon.
        var mirror = HELIOSTAT.get().defaultBlockState();
        for (int ray = 0; ray < SolarArc.RAYS; ray++) {
            int dx = SolarArc.east(ray), dz = SolarArc.south(ray);
            for (int d = 2; d <= 6; d++) {
                if (d == ((ray & 1) == 0 ? 4 : 6)) continue;
                var foot = well.offset(dx * d, 0, dz * d);
                level.setBlockAndUpdate(foot, mirror.setValue(HeliostatBlock.AIM, SolarArc.opposite(ray)));
            }
        }

        // Every socket, including unused extensions, has one survey mark
        // outside the petals. Keep drains, inlaid fixtures and utilities.
        var tile = AZIMUTH_TILE.get().defaultBlockState();
        for (var mark : AzimuthWalk.RING) {
            var foot = well.offset(mark.x(), -1, mark.z());
            var old = level.getBlockState(foot);
            if (old.is(MILL_FLOOR.get()) || old.is(BAY_PANEL.get()))
                level.setBlockAndUpdate(foot, AzimuthTileBlock.engraved(tile, mark));
        }

        // Recessed lights mark the circular aisle and its two entrances.
        var lens = INSET_LAMP.get().defaultBlockState().setValue(WorkLampBlock.FACING, Direction.UP);
        for (int sign : new int[]{-1, 1}) {
            for (int side : new int[]{-1, 1}) {
                level.setBlockAndUpdate(well.offset(2 * sign, -1, 6 * side), lens);
                level.setBlockAndUpdate(well.offset(6 * sign, -1, 2 * side), lens);
                level.setBlockAndUpdate(well.offset(sign, -1, side), lens);
            }
        }

        pipe(level, well.below());
        for (int x = 5; x <= 15; x++) pipe(level, base.offset(x, -1, 22));

        // The input rises before the store: burying it one block further
        // would bridge the two buses below the floor and starve the press.
        var storage = base.offset(5, 1, 13);
        level.setBlockAndUpdate(storage, POWER_ACCUMULATOR.get().defaultBlockState());
        port(level, storage, Role.POWER_OUT, Direction.DOWN);
        var inlet = well.north();
        cable(level, inlet);
        cable(level, inlet.below());
        for (int z = 21; z >= 15; z--) cable(level, base.offset(5, -1, z));
        cable(level, base.offset(5, 0, 15));
        cable(level, base.offset(5, 1, 15));
        cable(level, storage.south());
        cable(level, storage.below());
        cable(level, storage.below(2));
    }

    private static void port(ServerLevel level, BlockPos pos, Role role, Direction side) {
        BlockState state = level.getBlockState(pos);
        MachinePorts.resolve(level, pos, state).with(role, side).write(level, pos, state);
    }

    private static void pipe(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, FluidPipeBlock.connections(level, pos, FLUID_PIPE.get().defaultBlockState(), Set.of()));
    }

    private static void cable(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, PowerCableBlock.connections(level, pos, POWER_CABLE.get().defaultBlockState(), Set.of()));
    }
}
