package io.github.tki_sor.veilmatics.bootstrap;

import java.util.Map;
import io.github.tki_sor.veilmatics.server.HydraulicDrive;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 水车和轴沿点击面的法线放置，轮毂、轴承始终同轴。 */
class DriveBlock extends RotatedPillarBlock {
    private static final VoxelShape AXLE = box(5, 5, 0, 11, 11, 16);
    private final Map<Direction.Axis, VoxelShape> shapes;

    private DriveBlock(Properties properties, VoxelShape alongZ) {
        super(properties);
        shapes = Shapes.rotateAllAxis(alongZ);
    }

    static DriveBlock shaft(Properties properties) {
        return new DriveBlock(properties, AXLE);
    }

    static DriveBlock waterWheel(Properties properties) {
        return new Wheel(properties);
    }

    private static final class Wheel extends DriveBlock implements HydraulicDrive.Host {
        private Wheel(Properties properties) {
            super(properties, Shapes.or(AXLE, box(0, 0, 5, 16, 16, 11)));
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.get(state.getValue(AXIS));
    }
}
