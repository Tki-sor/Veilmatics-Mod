package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Four open sides share one passive bed; no block entity or transport tick.
/// The joint used by the block model is the same as that used for travel.
public final class FreightGalleryBlock extends Block {
    private static final VoxelShape BED = box(0, 0, 0, 16, 9, 16);

    public FreightGalleryBlock(Properties properties) {
        super(properties);
        var state = defaultBlockState();
        for (var side : Direction.Plane.HORIZONTAL) state = state.setValue(port(side), false);
        registerDefaultState(state);
    }

    private static BooleanProperty port(Direction side) {
        return switch (side) {
            case EAST -> BlockStateProperties.EAST;
            case WEST -> BlockStateProperties.WEST;
            case NORTH -> BlockStateProperties.NORTH;
            case SOUTH -> BlockStateProperties.SOUTH;
            default -> throw new IllegalArgumentException("horizontal gallery");
        };
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        for (var side : Direction.Plane.HORIZONTAL) builder.add(port(side));
    }

    static BlockState meet(BlockState state, Direction side, BlockState other) {
        var block = other.getBlock();
        boolean touches = block instanceof FreightGalleryBlock || block instanceof FreightHubBlock
                || block instanceof FreightGateBlock && FreightHubEntity.joint(state, side, other);
        return state.setValue(port(side), touches);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return joined(context.getLevel(), context.getClickedPos(), defaultBlockState());
    }

    public static BlockState joined(Level level, BlockPos pos, BlockState state) {
        for (var side : Direction.Plane.HORIZONTAL) {
            var next = PowerCableBlock.loaded(level, pos.relative(side));
            if (next != null) state = meet(state, side, next);
        }
        return state;
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                               BlockPos pos, Direction side, BlockPos at, BlockState other, RandomSource random) {
        return side.getAxis().isHorizontal() ? meet(state, side, other) : state;
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BED;
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        var rotated = state;
        for (var side : Direction.Plane.HORIZONTAL)
            rotated = rotated.setValue(port(turn.rotate(side)), state.getValue(port(side)));
        return rotated;
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        var mirrored = state;
        for (var side : Direction.Plane.HORIZONTAL)
            mirrored = mirrored.setValue(port(mirror.mirror(side)), state.getValue(port(side)));
        return mirrored;
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState before, boolean moved) {
        if (!before.is(this)) FreightHubEntity.changed(level, pos);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        FreightHubEntity.changed(level, pos);
    }
}
