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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Flush with the walking surface in a floor, flush with the casing in a wall.
/// Retain the work lamp's six faces, rotation and daylight sensor behaviour.
public final class InsetLampBlock extends WorkLampBlock {
    /// Four local edges of the lens, starting at its top and winding clockwise.
    /// A shared lens never carries a redstone signal between its panels.
    public static final IntegerProperty EDGES = IntegerProperty.create("edges", 0, 15);

    public InsetLampBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(EDGES, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(EDGES);
    }

    static Direction edge(Direction face, int index) {
        return switch (index) {
            case 0 -> face == Direction.UP ? Direction.SOUTH : face == Direction.DOWN ? Direction.NORTH : Direction.UP;
            case 1 -> face.getAxis().isHorizontal() ? face.getClockWise() : Direction.EAST;
            case 2, 3 -> edge(face, index - 2).getOpposite();
            default -> throw new IllegalArgumentException("Not a lens edge");
        };
    }

    private static int bit(Direction face, Direction side) {
        for (int i = 0; i < 4; i++) if (edge(face, i) == side) return 1 << i;
        return 0;
    }

    private boolean mates(Direction face, BlockState other) {
        return other.is(this) && other.getValue(FACING) == face;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var state = super.getStateForPlacement(context);
        var level = context.getLevel();
        Direction face = state.getValue(FACING);
        int mask = 0;
        for (int i = 0; i < 4; i++) {
            var next = context.getClickedPos().relative(edge(face, i));
            if (level.hasChunkAt(next) && mates(face, level.getBlockState(next))) mask |= 1 << i;
        }
        return state.setValue(EDGES, mask);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                     Direction side, BlockPos neighbor, BlockState other, RandomSource random) {
        Direction face = state.getValue(FACING);
        int bit = bit(face, side), old = state.getValue(EDGES);
        if (bit == 0) return state;
        return state.setValue(EDGES, mates(face, other) ? old | bit : old & ~bit);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        Direction face = state.getValue(FACING), next = rotation.rotate(face);
        int mask = 0;
        for (int i = 0; i < 4; i++)
            if ((state.getValue(EDGES) & 1 << i) != 0) mask |= bit(next, rotation.rotate(edge(face, i)));
        return state.setValue(FACING, next).setValue(EDGES, mask);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        Direction face = state.getValue(FACING), next = mirror.mirror(face);
        int mask = 0;
        for (int i = 0; i < 4; i++)
            if ((state.getValue(EDGES) & 1 << i) != 0) mask |= bit(next, mirror.mirror(edge(face, i)));
        return state.setValue(FACING, next).setValue(EDGES, mask);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.block();
    }
}
