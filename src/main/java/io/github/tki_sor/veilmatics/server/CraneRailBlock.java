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
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Passive runway: the blocks are the track, not a second network. End buffers
/// are baked only on a real end. They never stand in for the server's route check.
public final class CraneRailBlock extends Block {
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    public static final BooleanProperty LOW = BooleanProperty.create("low_end");
    public static final BooleanProperty HIGH = BooleanProperty.create("high_end");
    public static final BooleanProperty LEFT = BooleanProperty.create("low_seat");
    public static final BooleanProperty RIGHT = BooleanProperty.create("high_seat");
    private static final VoxelShape[] X = seats(true), Z = seats(false);

    private static VoxelShape[] seats(boolean alongX) {
        var spine = alongX ? box(0, 9, 3, 16, 16, 13) : box(3, 9, 0, 13, 16, 16);
        var low = alongX ? box(5, 13.75, 0, 11, 15.5, 3) : box(0, 13.75, 5, 3, 15.5, 11);
        var high = alongX ? box(5, 13.75, 13, 11, 15.5, 16) : box(13, 13.75, 5, 16, 15.5, 11);
        var north = alongX ? box(0, 8, 1.25, 2.5, 14.25, 14.75) : box(1.25, 8, 0, 14.75, 14.25, 2.5);
        var south = alongX ? box(13.5, 8, 1.25, 16, 14.25, 14.75) : box(1.25, 8, 13.5, 14.75, 14.25, 16);
        var shapes = new VoxelShape[16];
        for (int i = 0; i < shapes.length; i++) {
            var shape = spine;
            if ((i & 1) != 0) shape = Shapes.or(shape, low);
            if ((i & 2) != 0) shape = Shapes.or(shape, high);
            if ((i & 4) != 0) shape = Shapes.or(shape, north);
            if ((i & 8) != 0) shape = Shapes.or(shape, south);
            shapes[i] = shape;
        }
        return shapes;
    }

    public CraneRailBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.Z).setValue(LOW, true).setValue(HIGH, true)
                .setValue(LEFT, false).setValue(RIGHT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, LOW, HIGH, LEFT, RIGHT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int index = (state.getValue(LEFT) ? 1 : 0) | (state.getValue(RIGHT) ? 2 : 0)
                | (state.getValue(LOW) ? 4 : 0) | (state.getValue(HIGH) ? 8 : 0);
        return (state.getValue(AXIS) == Direction.Axis.X ? X : Z)[index];
    }

    static boolean continuous(@Nullable BlockState state, Direction side) {
        return state != null && state.getBlock() instanceof CraneRailBlock && state.getValue(AXIS) == side.getAxis();
    }

    static boolean buffer(@Nullable BlockState neighbor, Direction side) {
        return !continuous(neighbor, side)
                && (neighbor == null || !(neighbor.getBlock() instanceof BridgeCraneBlock)
                || neighbor.getValue(BridgeCraneBlock.FACING) != side.getOpposite());
    }

    private static Direction negative(Direction.Axis axis) {
        return axis == Direction.Axis.X ? Direction.WEST : Direction.NORTH;
    }

    private static Direction bearing(Direction.Axis axis) {
        return axis == Direction.Axis.X ? Direction.NORTH : Direction.WEST;
    }

    /// Pillars and the end of a transverse gallery beam can carry the
    /// flange. A parallel beam is a separate lane, not a cross-brace.
    static BlockState joint(BlockState state, Direction side, @Nullable BlockState neighbor) {
        if (side.getAxis().isVertical()) return state;
        boolean low = side.getAxisDirection() == Direction.AxisDirection.NEGATIVE;
        if (side.getAxis() == state.getValue(AXIS))
            return state.setValue(low ? LOW : HIGH, buffer(neighbor, side));
        boolean rests = neighbor != null && (neighbor.getBlock() instanceof PierColumnBlock
                || neighbor.getBlock() instanceof GalleryTrussBlock && neighbor.getValue(GalleryTrussBlock.AXIS) == side.getAxis());
        return state.setValue(low ? LEFT : RIGHT, rests);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var side = context.getClickedFace();
        var level = context.getLevel();
        var pos = context.getClickedPos();
        Direction.Axis axis = context.getHorizontalDirection().getAxis();
        if (side.getAxis().isHorizontal() && !buffer(PowerCableBlock.loaded(level, pos.relative(side.getOpposite())),
                side.getOpposite())) axis = side.getAxis();
        var next = defaultBlockState().setValue(AXIS, axis);
        for (var face : Direction.Plane.HORIZONTAL)
            next = joint(next, face, PowerCableBlock.loaded(level, pos.relative(face)));
        return next;
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                     Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        return joint(state, direction, neighbor);
    }

    private static BlockState turn(BlockState state, Direction low, Direction seat) {
        boolean across = seat.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        boolean flip = low.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        return state.setValue(AXIS, low.getAxis()).setValue(LOW, state.getValue(flip ? HIGH : LOW))
                .setValue(HIGH, state.getValue(flip ? LOW : HIGH))
                .setValue(LEFT, state.getValue(across ? RIGHT : LEFT))
                .setValue(RIGHT, state.getValue(across ? LEFT : RIGHT));
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return turn(state, rotation.rotate(negative(state.getValue(AXIS))), rotation.rotate(bearing(state.getValue(AXIS))));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return turn(state, mirror.mirror(negative(state.getValue(AXIS))), mirror.mirror(bearing(state.getValue(AXIS))));
    }
}
