package io.github.tki_sor.veilmatics.server;

import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A separately placed steel frame. Its shoe rests against a rail, saddle or blanking cap.
/// The shoe is visual only: a click on the pipe still reaches the pipe, and an adjacent belt
/// never acquires a pipe connection, a collision surface or an automatic support beneath it.
public final class PipeStandBlock extends Block implements SimpleWaterloggedBlock, PipeFitting.Support {
    public enum Seat implements StringRepresentable {
        NONE, SPAN, BAND, FITTING, CAP, VALVE, THROAT;
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final EnumProperty<Seat> SEAT = EnumProperty.create("seat", Seat.class);
    private static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateAll(Shapes.or(
            box(4, 5, 14, 12, 11, 16), box(5, 6, 3, 11, 10, 14),
            box(4.5, 5.5, 0, 11.5, 10.5, 3)));

    public PipeStandBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP)
                .setValue(SEAT, Seat.NONE).setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SEAT, WATERLOGGED);
    }

    @Override
    public @org.jspecify.annotations.Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var normal = context.getClickedFace();
        var at = pos.relative(normal.getOpposite());
        var backing = level.getBlockState(at);
        boolean bay = backing.getBlock() instanceof ConduitBlock || backing.getValueOrElse(TransportBlock.UNDER,false);
        boolean grip = bay && LoomBrace.grips(level,at,backing,normal);
        if (bay && !grip && !LoomBrace.deckTop(backing,normal)) return null;
        // Grow a bracket out of a wall, or back away from an existing tube. The second
        // case also permits continuing a downward post without manually turning it over.
        boolean hanging = grip || backing.getBlock() instanceof FluidPipeBlock || backing.getBlock() instanceof ShuttleValveBlock
                || backing.getBlock() instanceof SaddlePipeBlock && normal == Direction.DOWN
                || backing.is(this) && backing.getValue(FACING) == normal.getOpposite();
        return refresh(level, pos, defaultBlockState().setValue(FACING, hanging ? normal.getOpposite() : normal)
                .setValue(WATERLOGGED, level.getFluidState(pos).is(Fluids.WATER)));
    }

    static Seat shoe(BlockGetter world, BlockPos pos, BlockState pipe, Direction toward) {
        if (pipe.getBlock() instanceof ShuttleValveBlock)
            return (ShuttleValveBlock.sockets(pipe) & (1 << toward.getOpposite().ordinal())) == 0 ? Seat.VALVE : Seat.THROAT;
        return switch (PipeFitting.metal(world, pos, pipe)) {
            case NONE -> Seat.NONE;
            case SPAN -> Seat.SPAN;
            case BAND -> Seat.BAND;
            case FITTING -> {
                int count = 0;
                for (var side : FluidPipeBlock.SIDES)
                    if (pipe.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) count++;
                yield count == 1 ? Seat.CAP : Seat.FITTING;
            }
        };
    }

    // Only a post reaches the lower rail. A single mechanical register
    // occupies the neighbouring straight run, never both independent bores.
    static Seat support(BlockGetter world, BlockPos pos, BlockState pipe, Direction toward) {
        if (pipe.getBlock() instanceof SaddlePipeBlock)
            return toward == Direction.UP ? Seat.SPAN : Seat.NONE;
        return shoe(world, pos, pipe, toward);
    }

    private static BlockState refresh(Level level, BlockPos pos, BlockState state) {
        var at = pos.relative(state.getValue(FACING));
        var other = PowerCableBlock.loaded(level, at);
        return other == null ? state : state.setValue(SEAT, support(level, at, other, state.getValue(FACING)));
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved) {
        super.onPlace(state, level, pos, previous, moved);
        if (!level.isClientSide() && refresh(level, pos, state) != state) level.scheduleTick(pos, this, 1);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                     BlockPos pos, Direction face, BlockPos neighbor, BlockState other,
                                     RandomSource random) {
        if (state.getValue(WATERLOGGED)) ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return face == state.getValue(FACING) ? state.setValue(SEAT, support(level, neighbor, other, face)) : state;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // A clamp can disappear when the *next* pipe is cut; PipeFitting wakes only local seats.
        var fitted = refresh(level, pos, state);
        if (fitted != state) level.setBlock(pos, fitted, Block.UPDATE_CLIENTS);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state) {
        return !state.getValue(WATERLOGGED);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.defaultFluidState() : super.getFluidState(state);
    }
}
