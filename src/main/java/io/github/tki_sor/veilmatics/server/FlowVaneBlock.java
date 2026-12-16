package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.VaneWindow;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Rotor sight glass, clamped to one metering plane at a real port. FACING points toward the pipe,
/// not down the line. It never becomes a sink, a storage chamber, or a fluid bridge.
public final class FlowVaneBlock extends Block implements EntityBlock, PipeFitting.Support, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    public static final EnumProperty<PipeStandBlock.Seat> SEAT = PipeStandBlock.SEAT;
    private static final Map<Direction, VoxelShape> SHAPE = Shapes.rotateAll(Shapes.or(
            box(4.5, 5.5, 0, 11.5, 10.5, 1.5), box(1.7, 1.7, 1.5, 14.3, 14.3, 5),
            box(2.3, 2.3, 5, 13.7, 13.7, 7.6)));

    public FlowVaneBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.DOWN)
                .setValue(SEAT, PipeStandBlock.Seat.NONE).setValue(POWERED, false));
    }
    @Override public FlowVane newBlockEntity(BlockPos pos, BlockState state) {
        return new FlowVane(pos, state);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SEAT, POWERED);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE.get(state.getValue(FACING));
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
                || backing.getBlock() instanceof ShuttleValveBlock)) toward = toward.getOpposite();
        return fit(world, pos, defaultBlockState().setValue(FACING, toward));
    }

    static int mouths(ServerLevel server, BlockPos pos, Direction mount) {
        BlockPos at = pos.relative(mount);
        if (!PowerCableBlock.activePosition(server, at)) return 0;
        var tube = PowerCableBlock.loaded(server, at);
        if (tube == null) return 0;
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
        if (TransportBlockEntity.present(level, pos) instanceof FlowVane meter) meter.tick(level, actual);
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }
    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                             @Nullable Direction direction) {
        return direction != null && direction == state.getValue(FACING);
    }
    @Override protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(POWERED) ? 15 : 0;
    }
    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return direction == state.getValue(FACING) ? ownSignal(state, level, pos) : 0;
    }
    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return getSignal(state, level, pos, direction);
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof FlowVane meter ? meter.signal() : 0;
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        ComparatorOutput.updateTransport(level, pos, this);
        if (state.getValue(POWERED)) notifyTerminal(level, pos, state);
    }

    static void notifyTerminal(ServerLevel level, BlockPos pos, BlockState state) {
        var d = state.getValue(FACING).getOpposite();
        var terminal = pos.relative(d);
        if (!level.isLoaded(terminal)) return;
        var angle = net.minecraft.world.level.redstone.ExperimentalRedstoneUtils.initialOrientation(level, d, null);
        level.neighborChanged(terminal, state.getBlock(), angle);
        if (level.isAreaLoaded(terminal, 1))
            level.updateNeighborsAtExceptFromFacing(terminal, state.getBlock(), d.getOpposite(), angle);
    }

    public static Component text(String key, Object... args) {
        return Component.translatable("status.veilmatics.flow_vane." + key, args);
    }

    public static Component trip(VaneWindow.Trip trip) {
        return trip.delay == 0 ? text(trip == VaneWindow.Trip.QUIET ? "quiet" : "reverse")
                : text("timeout", trip.delay / io.github.tki_sor.veilmatics.simulation.Electrical.TICKS_PER_SECOND);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            if (!hit.getBlockPos().equals(pos) || !MachinePorts.permitted(actor, server, pos)
                    || !(TransportBlockEntity.present(server, pos) instanceof FlowVane meter)
                    || meter.getBlockState() != state) return InteractionResult.FAIL;
            actor.sendOverlayMessage(meter.turn(server, actor.isSecondaryUseActive()));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return TransportBlockEntity.present(level, pos) instanceof FlowVane meter
                ? meter.reading(level) : text("absent");
    }
}
