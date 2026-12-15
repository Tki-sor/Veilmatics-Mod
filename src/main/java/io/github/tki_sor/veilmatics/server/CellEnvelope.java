package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// North-facing bench, sight glass, two side clamps and the rear rectifier.
/// Only the fixed shell participates in collisions; raising a plate cannot move an entity.
final class CellEnvelope {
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
            Block.box(6, 14, 9, 10, 16, 13)));

    private CellEnvelope() {}

    static int outlets(MachinePorts ports, boolean blockedResidue) {
        Direction front = ports.front();
        Port main = port(front, ports.side(MachinePorts.Role.PRODUCT));
        Port waste = port(front, ports.side(MachinePorts.Role.BYPRODUCT));
        return main.pack(waste, blockedResidue);
    }

    private static Port port(Direction front, Direction side) {
        if (side == Direction.UP) return Port.UP;
        if (side == Direction.DOWN) return Port.DOWN;
        if (side == front) return Port.FRONT;
        if (side == front.getOpposite()) return Port.REAR;
        return side == front.getClockWise() ? Port.RIGHT : Port.LEFT;
    }

    static VoxelShape shape(Direction facing) { return FACES.get(facing); }
}
