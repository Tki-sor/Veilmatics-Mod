package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PairLedger;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A quarter-turn brake for two separate lines. Each pan counts pulses
/// on its own side, then drives the contact clockwise from that source.
/// The pin on the crown strikes once for every kit, even across an overrun.
public final class RatioBalanceBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty PULSE = BooleanProperty.create("pulse");
    public static final IntegerProperty BRAKES = IntegerProperty.create("brakes", 0, 3);
    private static final Map<Direction, VoxelShape> CASES = Shapes.rotateHorizontal(Shapes.or(
            box(1, 0, 1.5, 15, 4, 14.5), box(0, 1, 6, 16, 4, 10), box(6, 1, 0, 10, 4, 16),
            box(6, 4, 5.5, 10, 14, 10.5), box(.5, 6, 5.5, 5.5, 12.5, 10.5),
            box(10.5, 6, 5.5, 15.5, 12.5, 10.5), box(2, 10, 7, 14, 13, 9)));
    private static final String STATUS = "status.veilmatics.ratio_balance.";

    public RatioBalanceBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(BRAKES, 0).setValue(PULSE, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, BRAKES, PULSE);
    }

    @Override public RatioBalanceEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RatioBalanceEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CASES.get(state.getValue(FACING));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var face = context.getClickedFace();
        // Clip a cyan pan to an existing feeder. On the floor, the beam is
        // perpendicular to the line of sight and the cyan brake points away.
        return defaultBlockState().setValue(FACING, face.getAxis().isHorizontal() && !context.replacingClickedOnBlock()
                ? face.getOpposite().getClockWise() : context.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
                                              @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && TransportBlockEntity.present(server, pos) instanceof RatioBalanceEntity unit)
            unit.sample(server);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(level, pos) instanceof RatioBalanceEntity unit) unit.tick(level);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved) {
        if (level instanceof ServerLevel server && (!previous.is(this) || previous.getValue(FACING) != state.getValue(FACING))) {
            if (TransportBlockEntity.present(server, pos) instanceof RatioBalanceEntity unit) unit.mount(server);
            server.scheduleTick(pos, this, 1);
            if (previous.is(this)) notifyPins(server, pos, previous, state);
        }
    }

    private static Component text(String key, Object... args) {
        return Component.translatable(STATUS + key, args);
    }

    public static Component glance(BlockState state) {
        if (state.getValue(PULSE)) return text("done");
        if (state.getValue(BRAKES) != 0) return text("brake." + state.getValue(BRAKES));
        var input = state.getValue(FACING).getCounterClockWise();
        return text("pins", Component.translatable("factory.veilmatics.side." + input.getSerializedName()),
                Component.translatable("factory.veilmatics.side." + input.getOpposite().getSerializedName()));
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof RatioBalanceEntity unit)) return getName();
        var ledger = unit.ledger();
        if (!unit.connected()) return text("unknown");
        Component action = ledger.full() ? text("full") : unit.parked() ? text("parked")
                : ledger.brakeA() ? text("brake.1") : ledger.brakeB() ? text("brake.2")
                : ledger.owed() > 0 ? text("queue", ledger.owed()) : text("ready");
        return text("read", ledger.a(), ledger.quotaA(), ledger.b(), ledger.quotaB(), ledger.sets(), action);
    }

    private static int pan(BlockState state, BlockHitResult hit, BlockPos pos) {
        var axis = state.getValue(FACING).getClockWise();
        var delta = hit.getLocation().subtract(net.minecraft.world.phys.Vec3.atCenterOf(pos));
        double offset = axis.getStepX() * delta.x + axis.getStepZ() * delta.z;
        return offset < -.15 ? 1 : offset > .15 ? 2 : 0;
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                     Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || stack.getItem() instanceof PowerProbeItem || hit.getDirection() != Direction.UP)
            return InteractionResult.PASS;
        boolean shifted = player.isSecondaryUseActive();
        int pan = pan(state, hit, pos);
        if (!stack.isEmpty() && (shifted || pan == 0) || stack.isEmpty() && !MachineHints.handsEmpty(player))
            return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer actor) {
            if (!MachinePorts.permitted(actor, server, pos)
                    || !(TransportBlockEntity.present(server, pos) instanceof RatioBalanceEntity unit))
                return InteractionResult.FAIL;
            if (pan != 0 || shifted) {
                var actual = actor.getMainHandItem();
                int old = pan == 1 ? unit.ledger().quotaA() : unit.ledger().quotaB();
                int count = actual.isEmpty() ? 1 + Math.floorMod(old - 1 + (shifted ? -1 : 1), PairLedger.MAX)
                        : Math.clamp(actual.getCount(), 1, PairLedger.MAX);
                if (!unit.edit(server, pan, count)) {
                    actor.sendOverlayMessage(text("occupied"));
                    return InteractionResult.SUCCESS;
                }
            }
            actor.sendOverlayMessage(readStatus(server, pos, state));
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

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof RatioBalanceEntity unit ? unit.progress() : 0;
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }

    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction side) {
        return side != null && side.getAxis().isHorizontal();
    }

    @Override protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(BRAKES) != 0 || state.getValue(PULSE) ? 15 : 0;
    }

    private static boolean drives(BlockState state, Direction output) {
        Direction front = state.getValue(FACING);
        if (output == Direction.UP) return state.getValue(PULSE);
        int bit = output == front ? 1 : output == front.getOpposite() ? 2 : 0;
        return (state.getValue(BRAKES) & bit) != 0;
    }

    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return drives(state, side.getOpposite()) ? 15 : 0;
    }

    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return getSignal(state, level, pos, side);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        notifyPins(level, pos, state, defaultBlockState());
        ComparatorOutput.updateTransport(level, pos, this);
    }

    void notifyPins(ServerLevel server, BlockPos pos, BlockState previous, BlockState now) {
        for (var dir : Direction.values()) {
            if (drives(previous, dir) == drives(now, dir)) continue;
            var output = pos.relative(dir);
            if (!server.isLoaded(output)) continue;
            var orientation = ExperimentalRedstoneUtils.initialOrientation(server, dir, null);
            server.neighborChanged(output, this, orientation);
            if (server.isAreaLoaded(output, 1))
                server.updateNeighborsAtExceptFromFacing(output, this, dir.getOpposite(), orientation);
        }
    }
}
