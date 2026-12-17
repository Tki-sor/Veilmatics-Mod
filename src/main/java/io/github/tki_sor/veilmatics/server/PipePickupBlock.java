package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/// Both pickup heads use the same mounting plane. The clamp joins the
/// glass shoe only, never the liquid graph. The two instruments differ
/// in what they do with a receipt and which signal they expose.
abstract class PipePickupBlock extends Block implements EntityBlock, PipeFitting.Support, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    public static final EnumProperty<PipeStandBlock.Seat> SEAT = PipeStandBlock.SEAT;
    PipePickupBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.DOWN)
                .setValue(SEAT, PipeStandBlock.Seat.NONE).setValue(POWERED, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SEAT, POWERED);
    }
    @Override protected BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    private static BlockState fit(Level level, BlockPos pos, BlockState state) {
        var at = pos.relative(state.getValue(FACING));
        var pipe = PowerCableBlock.loaded(level, at);
        return pipe == null ? state : state.setValue(SEAT, PipeStandBlock.shoe(level, at, pipe, state.getValue(FACING)));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Direction toward = context.getClickedFace().getOpposite();
        var world = context.getLevel();
        // Aim at a pane in either build mode. If the player uses a wall first,
        // point out from the wall so a future tube meets the sensing shoe.
        var backing = PowerCableBlock.loaded(world, pos.relative(toward));
        if (backing == null || !(backing.getBlock() instanceof FluidPipeBlock
                || backing.getBlock() instanceof ShuttleValveBlock || Conduits.is(backing))) toward = toward.getOpposite();
        return fit(world, pos, defaultBlockState().setValue(FACING, toward));
    }

    static int mouths(ServerLevel server, BlockPos pos, Direction mount) {
        BlockPos at = pos.relative(mount);
        if (!PowerCableBlock.activePosition(server, at)) return 0;
        var tube = PowerCableBlock.loaded(server, at);
        if (tube == null) return 0;
        if (Conduits.is(tube)) return LoomGauge.mouths(server, at, mount.getOpposite());
        if (tube.getBlock() instanceof ShuttleValveBlock) {
            // A switch between A and B is a cessation at A, not a broken
            // instrument. Both branch ports remain available for selection.
            int mask = ShuttleValveBlock.sockets(tube);
            return (mask & (1 << mount.getOpposite().ordinal())) != 0 ? 0 : mask;
        }
        if (!(tube.getBlock() instanceof FluidPipeBlock)) return 0;
        int mask = 0;
        for (Direction side : FluidPipeBlock.SIDES)
            if (FluidPipeBlock.coupled(tube, side)) mask |= 1 << side.ordinal();
        return mask;
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState before, boolean moved) {
        super.onPlace(state, level, pos, before, moved);
        if (!level.isClientSide() && (!before.is(this) || before.getValue(FACING) != state.getValue(FACING)))
            level.scheduleTick(pos, this, 1);
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                                BlockPos pos, Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        if (side != state.getValue(FACING)) return state;
        ticks.scheduleTick(pos, this, 1);
        return state.setValue(SEAT, PipeStandBlock.shoe(level, other, neighbor, side));
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var actual = fit(level, pos, state);
        if (state != actual) level.setBlock(pos, actual, UPDATE_CLIENTS);
        if (TransportBlockEntity.present(level, pos) instanceof PipePickup meter) meter.tick(level, actual);
    }

}
