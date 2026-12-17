package io.github.tki_sor.veilmatics.server;

import java.util.Map;
import java.util.function.UnaryOperator;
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
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Stackable pier. The web is continuous; only the foot, capital and actual
/// side bearings interrupt it. All seven flags are derived locally on placement.
public class PierColumnBlock extends Block implements SimpleWaterloggedBlock {
    private static final BooleanProperty BASE = BooleanProperty.create("foot");
    private static final BooleanProperty CAP = BooleanProperty.create("capital");
    private static final BooleanProperty WET = BlockStateProperties.WATERLOGGED;
    private static final Map<Direction, BooleanProperty> SOCKET = Map.of(
            Direction.NORTH, BlockStateProperties.NORTH, Direction.EAST, BlockStateProperties.EAST,
            Direction.SOUTH, BlockStateProperties.SOUTH, Direction.WEST, BlockStateProperties.WEST);
    private static final VoxelShape[] SHAPES = shapes();

    public PierColumnBlock(Properties properties) {
        super(properties);
        var stand = defaultBlockState().setValue(BASE, true).setValue(CAP, true).setValue(WET, false);
        for (var socket : SOCKET.values()) stand = stand.setValue(socket, false);
        registerDefaultState(stand);
    }

    private static VoxelShape[] shapes() {
        VoxelShape[] cache = new VoxelShape[64];
        var spine = box(4, 0, 4, 12, 16, 12);
        var base = Shapes.or(box(1, 0, 1, 15, 2, 15), box(3, 2, 3, 13, 4, 13));
        var cap = box(2, 14, 2, 14, 16, 14);
        var brackets = Shapes.rotateHorizontal(box(5, 9, 0, 11, 15, 4));
        for (int mask = 0; mask < cache.length; mask++) {
            var shape = spine;
            if ((mask & 16) != 0) shape = Shapes.or(shape, base);
            if ((mask & 32) != 0) shape = Shapes.or(shape, cap);
            for (var side : Direction.Plane.HORIZONTAL) {
                if ((mask & 1 << side.get2DDataValue()) != 0) shape = Shapes.or(shape, brackets.get(side));
            }
            cache[mask] = shape;
        }
        return cache;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BASE, CAP, WET, BlockStateProperties.NORTH, BlockStateProperties.EAST,
                BlockStateProperties.SOUTH, BlockStateProperties.WEST);
    }

    static BlockState joint(BlockState state, Direction face, @Nullable BlockState beside) {
        if (face.getAxis().isVertical()) {
            return state.setValue(face == Direction.UP ? CAP : BASE,
                    beside == null || !(beside.getBlock() instanceof PierColumnBlock));
        }
        boolean cantilever = beside != null && (beside.getBlock() instanceof GalleryTrussBlock
                        && beside.getValue(GalleryTrussBlock.AXIS) == face.getAxis()
                || beside.getBlock() instanceof HeronLampBlock
                        && beside.getValue(HeronLampBlock.MOUNT) == AttachFace.WALL
                        && beside.getValue(HeronLampBlock.FACING) == face
                || beside.getBlock() instanceof CraneRailBlock || beside.getBlock() instanceof BridgeCraneBlock);
        return state.setValue(SOCKET.get(face), cantilever);
    }

    static BlockState fitted(BlockState state, LevelReader level, BlockPos pos) {
        for (var face : Direction.values()) {
            var next = pos.relative(face);
            state = joint(state, face, level.hasChunkAt(next) ? level.getBlockState(next) : null);
        }
        return state;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        return fitted(defaultBlockState().setValue(WET, level.getFluidState(pos).is(Fluids.WATER)), level, pos);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                      Direction face, BlockPos neighbor, BlockState other, RandomSource random) {
        if (state.getValue(WET)) ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return joint(state, face, other);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WET) ? Fluids.WATER.defaultFluidState() : super.getFluidState(state);
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state) {
        return !state.getValue(WET);
    }

    private static BlockState turn(BlockState old, UnaryOperator<Direction> transform) {
        BlockState next = old;
        for (var side : Direction.Plane.HORIZONTAL)
            next = next.setValue(SOCKET.get(transform.apply(side)), old.getValue(SOCKET.get(side)));
        return next;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return turn(state, rotation::rotate);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return turn(state, mirror::mirror);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[mask(state)];
    }

    static int mask(BlockState state) {
        int mask = (state.getValue(BASE) ? 16 : 0) | (state.getValue(CAP) ? 32 : 0);
        for (var side : Direction.Plane.HORIZONTAL)
            if (state.getValue(SOCKET.get(side))) mask |= 1 << side.get2DDataValue();
        return mask;
    }
}
