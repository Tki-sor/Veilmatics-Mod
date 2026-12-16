package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// North-facing bench, sight glass, two side clamps and the rear rectifier.
/// Only the fixed shell participates in collisions; raising a plate cannot move an entity.
public final class CellEnvelope {
    private static final Map<Direction, VoxelShape> FACES = Shapes.rotateHorizontal(Shapes.or(
            Block.box(0, 0, 0, 16, 3, 16),
            Block.box(1, 3, 1, 15, 10, 12),
            Block.box(0, 3, 4, 2, 10, 10),
            Block.box(14, 3, 4, 16, 10, 10),
            Block.box(5, 3, 0, 11, 8, 2),
            Block.box(1, 3, 11, 15, 4, 15),
            Block.box(1, 4, 11, 3, 12, 15),
            Block.box(13, 4, 11, 15, 12, 15),
            Block.box(5, 4, 11, 11, 7, 16),
            Block.box(1, 12, 11, 15, 13, 15),
            Block.box(2, 13, 9, 14, 15, 14),
            Block.box(2, 12, 4, 6, 15, 10),
            Block.box(10, 12, 4, 14, 15, 10),
            // The two fixed pole shoes stand proud of the bridge. Preserve an open
            // notch between them for the optional top feed and the player's view.
            Block.box(2, 15, 4, 6, 16, 8),
            Block.box(10, 15, 4, 14, 16, 8)));

    private static final Direction[] CHECK_ORDER = {
            Direction.DOWN, Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH, Direction.UP
    };

    private CellEnvelope() {}

    /// The server has already resolved the configurable MEDIUM face when it baked the
    /// neighbour's connection mask. Do not guess from the machine's default port, query
    /// inventories, or follow a pipe beyond this one shared face. No client-side network.
    public static @Nullable Direction connectedPipe(Level level, BlockPos cell, int ceiling) {
        var cursor = new BlockPos.MutableBlockPos();
        for (Direction side : CHECK_ORDER) {
            cursor.setWithOffset(cell, side);
            if (cursor.getY() > ceiling || !level.isInWorldBounds(cursor)) continue;
            boolean across = (cell.getX() >> 4) != (cursor.getX() >> 4)
                    || (cell.getZ() >> 4) != (cursor.getZ() >> 4);
            if (across && !level.hasChunkAt(cursor)) continue;
            var pipe = level.getBlockState(cursor);
            if (pipe.getBlock() instanceof FluidPipeBlock
                    && pipe.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side.getOpposite()))) return side;
        }
        return null;
    }

    static int outlets(MachinePorts ports, boolean blockedResidue) {
        Direction front = ports.front();
        Port main = port(front, ports.side(MachinePorts.Role.PRODUCT));
        Port waste = port(front, ports.side(MachinePorts.Role.BYPRODUCT));
        return main.pack(waste, blockedResidue);
    }

    public static Port port(Direction front, Direction side) {
        if (side == Direction.UP) return Port.UP;
        if (side == Direction.DOWN) return Port.DOWN;
        if (side == front) return Port.FRONT;
        if (side == front.getOpposite()) return Port.REAR;
        return side == front.getClockWise() ? Port.RIGHT : Port.LEFT;
    }

    static VoxelShape shape(Direction facing) { return FACES.get(facing); }
}
