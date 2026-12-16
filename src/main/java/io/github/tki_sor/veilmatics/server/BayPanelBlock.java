package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/// Four ordinary, independently removable slabs form one broad access hatch.
/// The stamped corner is saved, not derived in the renderer from world parity:
/// copying a bay by one block, or rotating it, keeps its pull in one piece.
public final class BayPanelBlock extends Block {
    public static final EnumProperty<Direction> CORNER = BlockStateProperties.HORIZONTAL_FACING;

    public BayPanelBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(CORNER, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CORNER);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        var face = context.getClickedFace().getOpposite();
        return defaultBlockState().setValue(CORNER, extend(context.getLevel(), pos, face));
    }

    /// N / E / S / W mark the north-west, north-east, south-east and south-west stamps.
    public static Direction grid(int x, int z) {
        if ((z & 1) == 0) return (x & 1) == 0 ? Direction.NORTH : Direction.EAST;
        return (x & 1) == 0 ? Direction.WEST : Direction.SOUTH;
    }

    private Direction extend(BlockGetter level, BlockPos pos, Direction preferred) {
        // Directly clicking a panel end is an explicit alignment choice; when
        // filling the centre of a slab, follow the majority of its neighbours.
        int east = 0, south = 0;
        for (var side : Direction.Plane.HORIZONTAL) {
            var neighbour = level.getBlockState(pos.relative(side));
            if (!neighbour.is(this)) continue;
            var stamp = flip(neighbour.getValue(CORNER), side.getAxis());
            if (side == preferred) return stamp;
            east += stamp == Direction.EAST || stamp == Direction.SOUTH ? 1 : -1;
            south += stamp == Direction.SOUTH || stamp == Direction.WEST ? 1 : -1;
        }
        return grid(east == 0 ? pos.getX() : east > 0 ? 1 : 0, south == 0 ? pos.getZ() : south > 0 ? 1 : 0);
    }

    private static Direction flip(Direction corner, Direction.Axis axis) {
        boolean east = corner == Direction.EAST || corner == Direction.SOUTH;
        boolean south = corner == Direction.SOUTH || corner == Direction.WEST;
        return grid(east ^ (axis == Direction.Axis.X) ? 1 : 0, south ^ (axis == Direction.Axis.Z) ? 1 : 0);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(CORNER, rotation.rotate(state.getValue(CORNER)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return switch (mirror) {
            case NONE -> state;
            case LEFT_RIGHT -> state.setValue(CORNER, flip(state.getValue(CORNER), Direction.Axis.Z));
            case FRONT_BACK -> state.setValue(CORNER, flip(state.getValue(CORNER), Direction.Axis.X));
        };
    }
}
