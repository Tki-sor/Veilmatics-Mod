package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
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

/// Mechanical counter clamped to an existing pane. FACING points toward the pipe,
/// not down the line. It never becomes a sink, a storage chamber, or a fluid bridge.
public final class DoseMeterBlock extends Block implements EntityBlock, PipeFitting.Support, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    public static final EnumProperty<PipeStandBlock.Seat> SEAT = PipeStandBlock.SEAT;
    private static final Map<Direction, VoxelShape> SHAPE = Shapes.rotateAll(Shapes.or(
            box(4.5, 5.5, 0, 11.5, 10.5, 1.5), box(2, 2.5, 1.5, 14, 13.5, 5),
            box(2.5, 3, 5, 13.5, 13, 7)));

    public DoseMeterBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.DOWN)
                .setValue(SEAT, PipeStandBlock.Seat.NONE).setValue(POWERED, false));
    }
    @Override public DoseMeter newBlockEntity(BlockPos pos, BlockState state) {
        return new DoseMeter(pos, state);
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
                || backing.getBlock() instanceof ShuttleValveBlock || Conduits.is(backing))) toward = toward.getOpposite();
        return fit(world, pos, defaultBlockState().setValue(FACING, toward));
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState before, boolean moved) {
        super.onPlace(state, level, pos, before, moved);
        if (!level.isClientSide() && fit(level, pos, state) != state) level.scheduleTick(pos, this, 1);
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        return side == state.getValue(FACING)
                ? state.setValue(SEAT, PipeStandBlock.shoe(level, other, neighbor, side)) : state;
    }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var actual = fit(level, pos, state);
        if (state != actual) level.setBlock(pos, actual, UPDATE_CLIENTS);
        if (level.getBlockEntity(pos) instanceof DoseMeter meter) meter.tick(level, actual);
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }
    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                             @Nullable Direction direction) {
        return direction != null && direction != state.getValue(FACING).getOpposite();
    }
    @Override protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(POWERED) ? 15 : 0;
    }
    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return direction == state.getValue(FACING).getOpposite() ? 0 : ownSignal(state, level, pos);
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof DoseMeter meter ? meter.signal() : 0;
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (ComparatorOutput.canNotify(level, pos)) ComparatorOutput.update(level, pos, this);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server
                && server.getBlockEntity(pos) instanceof DoseMeter meter) {
            if (!MachinePorts.permitted(actor, server, pos)) return InteractionResult.FAIL;
            boolean reset = actor.isSecondaryUseActive();
            meter.turn(server, reset);
            actor.sendOverlayMessage(Component.translatable(reset ? "status.veilmatics.dose_meter.reset"
                    : "status.veilmatics.dose_meter.step", EngineeringUnits.volume(meter.stepMb())));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof DoseMeter meter
                ? LoomGauge.label(level, pos, state, meter.reading(state.getValue(SEAT) != PipeStandBlock.Seat.NONE
                        || LoomGauge.id(level, pos.relative(state.getValue(FACING)), state.getValue(FACING).getOpposite()) > 0))
                : Component.translatable("status.veilmatics.dose_meter.absent");
    }
}
