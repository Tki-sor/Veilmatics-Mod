package io.github.tki_sor.veilmatics.server;

import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Low apron, exchanger, recessed die, shoulder pedestals and the lock bar.
/// Pick the fixed shoulders, not an animated collision shape that shoves entities.
final class AssemblyEnvelope {
    private static final Map<Direction, VoxelShape> FACES = Shapes.rotateHorizontal(Shapes.or(
            Block.box(0, 0, 0, 16, 4, 16),
            Block.box(1, 4, 1, 15, 5, 15),
            Block.box(4, 4, 0, 12, 6, 2),
            Block.box(0, 4, 3, 2, 6, 10),
            Block.box(14, 4, 3, 16, 6, 10),
            Block.box(4, 5, 4, 12, 6, 10),
            Block.box(5, 4, 12, 11, 8, 16),
            Block.box(1, 5, 10, 5, 12, 15),
            Block.box(11, 5, 10, 15, 12, 15)));

    private AssemblyEnvelope() {}

    static VoxelShape shape(Direction facing) { return FACES.get(facing); }
}
