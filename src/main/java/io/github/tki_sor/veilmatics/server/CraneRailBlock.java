package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Passive runway: the blocks are the track, not a second network. End buffers
/// are baked only on a real end. They never stand in for the server's route check.
public final class CraneRailBlock extends Block {
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    public static final BooleanProperty LOW = BooleanProperty.create("low_end");
    public static final BooleanProperty HIGH = BooleanProperty.create("high_end");
    private static final VoxelShape X = box(0, 9, 3, 16, 16, 13);
    private static final VoxelShape Z = box(3, 9, 0, 13, 16, 16);

    public CraneRailBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.Z).setValue(LOW, true).setValue(HIGH, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, LOW, HIGH);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(AXIS) == Direction.Axis.X ? X : Z;
    }

    static boolean continuous(@Nullable BlockState state, Direction side) {
        return state != null && state.getBlock() instanceof CraneRailBlock && state.getValue(AXIS) == side.getAxis();
    }

    private static boolean buffer(@Nullable BlockState neighbor, Direction side) {
        return !continuous(neighbor, side)
                && (neighbor == null || !(neighbor.getBlock() instanceof BridgeCraneBlock)
                || neighbor.getValue(BridgeCraneBlock.FACING) != side.getOpposite());
    }

    private static Direction negative(Direction.Axis axis) {
        return axis == Direction.Axis.X ? Direction.WEST : Direction.NORTH;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var side = context.getClickedFace();
        var level = context.getLevel();
        var pos = context.getClickedPos();
        Direction.Axis axis = context.getHorizontalDirection().getAxis();
        if (side.getAxis().isHorizontal() && !buffer(PowerCableBlock.loaded(level, pos.relative(side.getOpposite())),
                side.getOpposite())) axis = side.getAxis();
        Direction low = negative(axis), high = low.getOpposite();
        return defaultBlockState().setValue(AXIS, axis)
                .setValue(LOW, buffer(PowerCableBlock.loaded(level, pos.relative(low)), low))
                .setValue(HIGH, buffer(PowerCableBlock.loaded(level, pos.relative(high)), high));
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                     Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        if (direction.getAxis() != state.getValue(AXIS)) return state;
        return state.setValue(direction.getAxisDirection() == Direction.AxisDirection.NEGATIVE ? LOW : HIGH,
                buffer(neighbor, direction));
    }

    private static BlockState turn(BlockState state, Direction low) {
        boolean flip = low.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        return state.setValue(AXIS, low.getAxis()).setValue(LOW, state.getValue(flip ? HIGH : LOW))
                .setValue(HIGH, state.getValue(flip ? LOW : HIGH));
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return turn(state, rotation.rotate(negative(state.getValue(AXIS))));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return turn(state, mirror.mirror(negative(state.getValue(AXIS))));
    }
}
