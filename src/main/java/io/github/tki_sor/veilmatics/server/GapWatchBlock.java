package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.BeatWatch;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A machine-pace watchdog, not a pulse generator. Connect the blue lug to
/// a counter, the lilac lug to a planned-stop switch, and either side to a bell.
public final class GapWatchBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final int READY = 0, WATCH = 1, LATE = 2, HELD = 3, LEARN = 4;
    private static final String STATUS = "status.veilmatics.gap_watch.";
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty PHASE = IntegerProperty.create("phase", 0, LEARN + 2);
    private static final Map<Direction, VoxelShape> CASES = Shapes.rotateHorizontal(Shapes.or(
            box(1, 0, 1, 15, 5, 15), box(2, 5, 2, 14, 8.25, 14),
            box(0, 2, 5, 16, 6, 11), box(5, 1, 0, 11, 5.75, 16)));

    public GapWatchBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(PHASE, READY));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PHASE);
    }

    public static int light(BlockState state) {
        return switch (state.getValue(PHASE)) {
            case READY, HELD -> 0;
            case LATE -> 9;
            default -> 3;
        };
    }

    @Override public GapWatchEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new GapWatchEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CASES.get(state.getValue(FACING));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var side = context.getClickedFace();
        return defaultBlockState().setValue(FACING, side.getAxis().isHorizontal() && !context.replacingClickedOnBlock()
                ? side.getOpposite() : context.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
                                               @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && TransportBlockEntity.present(server, pos) instanceof GapWatchEntity unit)
            unit.sample(server);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(level, pos) instanceof GapWatchEntity unit) unit.tick(level);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved) {
        if (level instanceof ServerLevel server && (!previous.is(this)
                || previous.getValue(FACING) != state.getValue(FACING))) {
            server.scheduleTick(pos, this, 1);
            if (previous.is(this)) notifyPowered(server, pos, previous);
        }
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                     Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || stack.getItem() instanceof PowerProbeItem
                || hit.getDirection() != Direction.UP || !stack.isEmpty() && player.isSecondaryUseActive())
            return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer actor) {
            if (!MachinePorts.permitted(actor, server, pos)
                    || !(TransportBlockEntity.present(server, pos) instanceof GapWatchEntity unit))
                return InteractionResult.FAIL;
            var actual = actor.getMainHandItem();
            BeatWatch next = !actual.isEmpty() ? unit.watch().seconds(actual.getCount())
                    : actor.isSecondaryUseActive() ? unit.watch().learn() : unit.watch().step();
            unit.set(server, next);
            actor.sendOverlayMessage(Component.translatable(STATUS + (next.learning() ? "listening" : "adjusted"),
                    duration(next.limit())));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                          Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer actor)
            actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    private static String duration(int ticks) { return EngineeringUnits.duration(Electrical.seconds(ticks)); }

    public static Component glance(BlockState state) {
        int phase = state.getValue(PHASE);
        if (phase >= LEARN) return Component.translatable(STATUS + "learn", phase - LEARN);
        if (phase == READY) return Component.translatable(STATUS + "wire",
                Component.translatable("factory.veilmatics.side." + state.getValue(FACING).getSerializedName()));
        return Component.translatable(STATUS + (phase == LATE ? "late" : phase == WATCH ? "watch" : "held"));
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof GapWatchEntity unit)) return getName();
        var watch = unit.watch();
        int phase = unit.phase(level.getGameTime());
        if (phase >= LEARN) return Component.translatable(STATUS + "learn", watch.samples());
        if (phase == READY || phase == HELD)
            return Component.translatable(STATUS + (phase == HELD ? "parked" : "waiting"), duration(watch.limit()));
        return Component.translatable(STATUS + (phase == LATE ? "overdue" : "tracking"),
                duration(watch.elapsed(level.getGameTime())), duration(watch.limit()));
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        int phase = state.getValue(PHASE);
        return phase == WATCH ? 3 : phase == LATE ? 15 : Math.max(0, phase - LEARN);
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }
    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction direction) {
        return direction != null && direction.getAxis().isHorizontal();
    }

    @Override protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(PHASE) == LATE ? 15 : 0;
    }

    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return side.getAxis().isHorizontal() && side.getAxis() != state.getValue(FACING).getAxis()
                ? ownSignal(state, level, pos) : 0;
    }

    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return getSignal(state, level, pos, side);
    }

    void move(ServerLevel level, BlockPos pos, BlockState previous, int phase) {
        var next = previous.setValue(PHASE, phase);
        if (next == previous || !level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return;
        if (phase == LATE || previous.getValue(PHASE) == LATE)
            notifyPowered(level, pos, phase == LATE ? next : previous);
        ComparatorOutput.updateTransport(level, pos, this);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        notifyPowered(level, pos, state);
        ComparatorOutput.updateTransport(level, pos, this);
    }

    private void notifyPowered(ServerLevel level, BlockPos pos, BlockState state) {
        var front = state.getValue(FACING);
        if (state.getValue(PHASE) != LATE) return;
        ring(level, pos, front.getCounterClockWise());
        ring(level, pos, front.getClockWise());
    }

    private void ring(ServerLevel level, BlockPos pos, Direction side) {
        var output = pos.relative(side);
        if (!level.isLoaded(output)) return;
        var orientation = ExperimentalRedstoneUtils.initialOrientation(level, side, null);
        level.neighborChanged(output, this, orientation);
        if (level.isAreaLoaded(output, 1)) level.updateNeighborsAtExceptFromFacing(output, this, side.getOpposite(), orientation);
    }
}
