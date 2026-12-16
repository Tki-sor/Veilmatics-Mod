package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Witness;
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

/// Two independent inputs, a rear inhibit and a separate vertical trip pin.
/// Faults are visible and retained until acknowledged. This is not a bill
/// accumulator: two events on a single line are a fault rather than credit.
public final class WitnessRelayBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty FLAG = IntegerProperty.create("flag", 0, 2);
    private static final Map<Direction, VoxelShape> CASES = Shapes.rotateHorizontal(Shapes.or(
            box(.5, 0, 1, 15.5, 5, 15), box(0, 1, 6, 16, 4, 10), box(6, 1, 0, 10, 4, 16),
            box(5, 5, 5, 11, 9.25, 11), box(1, 5, 3, 4, 8, 13), box(12, 5, 3, 15, 8, 13)));
    private static final String STATUS = "status.veilmatics.witness_relay.";

    public WitnessRelayBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(FLAG, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FLAG);
    }

    @Override public WitnessRelayEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WitnessRelayEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CASES.get(state.getValue(FACING));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var face = context.getClickedFace();
        // Place against a sender to attach A directly. Place on the floor
        // to point the release contact along the line of sight.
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
        if (level instanceof ServerLevel server && TransportBlockEntity.present(server, pos) instanceof WitnessRelayEntity unit)
            unit.sample(server);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(level, pos) instanceof WitnessRelayEntity unit) unit.tick(level);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved) {
        if (level instanceof ServerLevel server && (!previous.is(this) || previous.getValue(FACING) != state.getValue(FACING))) {
            if (TransportBlockEntity.present(server, pos) instanceof WitnessRelayEntity unit) unit.mount(server);
            server.scheduleTick(pos, this, 1);
            if (previous.is(this)) notifyPins(server, pos, previous, state);
        }
    }

    private static Component text(String key, Object... args) {
        return Component.translatable(STATUS + key, args);
    }

    public static Component glance(BlockState state) {
        int signal = state.getValue(FLAG);
        if (signal != 0) return text(signal == 2 ? "trip" : "go");
        return text("facing", Component.translatable("factory.veilmatics.side." +
                state.getValue(FACING).getSerializedName()));
    }

    public static Component mode(Witness.Mode selection) {
        return text("mode." + selection.ordinal());
    }

    public static Component reason(Witness.Trip code) { return text("trip." + code.ordinal()); }

    public static Component action(Witness latch, int pins) {
        if (latch.tripped()) return reason(latch.trip());
        if ((pins & Witness.RESET) != 0) return text("stop");
        if (latch.passing()) return text("go");
        if (latch.first() != 0) return text(latch.first() == Witness.A ? "wait_b" : "wait_a",
                EngineeringUnits.duration(Electrical.seconds(latch.left())));
        return text("live." + (pins & 3));
    }

    @Override public Component readStatus(ServerLevel server, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(server, pos) instanceof WitnessRelayEntity unit))
            return Component.translatable("status.veilmatics.power_probe.unloaded");
        var latch = unit.cycle();
        var setting = mode(latch.mode());
        if (latch.mode().timed()) setting = text("window", setting,
                EngineeringUnits.duration(Electrical.seconds(latch.window())));
        return text("read", setting, unit.connected() ? action(latch, unit.pins()) : text("unknown"));
    }

    private static int control(BlockState state, BlockHitResult hit, BlockPos pos) {
        var axis = state.getValue(FACING).getClockWise();
        var delta = hit.getLocation().subtract(net.minecraft.world.phys.Vec3.atCenterOf(pos));
        double offset = axis.getStepX() * delta.x + axis.getStepZ() * delta.z;
        return offset < -.18 ? 1 : offset > .18 ? 2 : 0;
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                     Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || stack.isEmpty() || stack.getItem() instanceof PowerProbeItem
                || hit.getDirection() != Direction.UP || player.isSecondaryUseActive()
                || control(state, hit, pos) != 2) return InteractionResult.PASS;
        return operate(state, level, pos, player, hit, stack);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                          Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        return operate(state, level, pos, player, hit, ItemStack.EMPTY);
    }

    private InteractionResult operate(BlockState state, Level level, BlockPos pos, Player player,
                                       BlockHitResult hit, ItemStack held) {
        if (!hit.getBlockPos().equals(pos) || !ItemStack.matches(held, player.getMainHandItem()))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer actor) {
            if (!MachinePorts.permitted(actor, server, pos)
                    || !(TransportBlockEntity.present(server, pos) instanceof WitnessRelayEntity unit)
                    || unit.getBlockState() != state) return InteractionResult.FAIL;
            boolean reverse = actor.isSecondaryUseActive();
            int which = hit.getDirection() == Direction.UP ? control(state, hit, pos) : 0;
            boolean reset = which == 0 && hit.getDirection() == Direction.UP && (reverse || unit.cycle().tripped());
            if (reset || which != 0) {
                if (which == 2 && !unit.cycle().mode().timed()) {
                    actor.sendOverlayMessage(text("no_time"));
                    return InteractionResult.SUCCESS;
                }
                if (!unit.adjust(server, which, reverse ? -1 : 1, held.getCount())) {
                    actor.sendOverlayMessage(text("busy"));
                    return InteractionResult.SUCCESS;
                }
            }
            actor.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof WitnessRelayEntity unit ? unit.strength() : 0;
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }

    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction side) {
        return side != null && side.getAxis().isHorizontal();
    }

    @Override protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(FLAG) != 0 ? 15 : 0;
    }

    private static boolean drives(BlockState state, Direction output) {
        int flag = state.getValue(FLAG);
        return flag == 1 && output == state.getValue(FACING) || flag == 2 && output == Direction.UP;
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
