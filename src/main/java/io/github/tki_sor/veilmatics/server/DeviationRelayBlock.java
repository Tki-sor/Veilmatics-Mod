package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Deviation;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Compare two live public readings on a common scale. The face drives
/// the correction, the roof terminal reports a missing or incompatible
/// reading. The side axles are mechanical inputs, never redstone probes.
public final class DeviationRelayBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty FLAG = IntegerProperty.create("flag", 0, 2);
    private static final Map<Direction, VoxelShape> CASES = Shapes.rotateHorizontal(Shapes.or(
            box(.5, 0, 1, 15.5, 5, 15), box(0, 5, 6, 3.2, 9.85, 10), box(12.8, 5, 6, 16, 9.85, 10),
            box(6, 1, 0, 10, 4, 1), box(1, 5, 1.75, 15, 7.95, 11),
            box(1, 5, 11, 15, 7.62, 14.5), box(6.5, 6, 14, 9.5, 8, 15)));
    private static final String STATUS = "status.veilmatics.deviation_relay.";

    public DeviationRelayBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(FLAG, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FLAG);
    }

    @Override public DeviationRelayEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DeviationRelayEntity(pos, state);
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

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(level, pos) instanceof DeviationRelayEntity unit) unit.tick(level);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved) {
        if (level instanceof ServerLevel server && (!previous.is(this) || previous.getValue(FACING) != state.getValue(FACING))) {
            server.scheduleTick(pos, this, 1);
            if (previous.is(this)) notifyPins(server, pos, previous, state);
        }
    }

    static Component text(String key, Object... args) {
        return Component.translatable(STATUS + key, args);
    }

    public static Component glance(BlockState state) {
        return text("flag." + state.getValue(FLAG));
    }

    public static Component mode(Deviation.Side side) {
        return text("side." + side.ordinal());
    }

    public static Component condition(Deviation.Result result) {
        return text("state." + result.condition().ordinal(), result.difference());
    }

    @Override public Component readStatus(ServerLevel server, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(server, pos) instanceof DeviationRelayEntity unit))
            return Component.translatable("status.veilmatics.power_probe.unloaded");
        return unit.diagnosis(server);
    }

    private static int control(BlockState state, BlockHitResult hit, BlockPos pos) {
        var axis = state.getValue(FACING).getClockWise();
        var delta = hit.getLocation().subtract(net.minecraft.world.phys.Vec3.atCenterOf(pos));
        double offset = axis.getStepX() * delta.x + axis.getStepZ() * delta.z;
        return offset < -.18 ? 1 : offset > .18 ? 2 : 0;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                          Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer actor) {
            if (!hit.getBlockPos().equals(pos) || !MachinePorts.permitted(actor, server, pos)
                    || !(TransportBlockEntity.present(server, pos) instanceof DeviationRelayEntity unit)
                    || unit.getBlockState() != state) return InteractionResult.FAIL;
            if (hit.getDirection() == Direction.UP) {
                var dial = unit.dial();
                boolean secondary = actor.isSecondaryUseActive();
                var next = switch (control(state, hit, pos)) {
                    case 1 -> dial.adjust(secondary ? -4 : -1);
                    case 2 -> dial.adjust(secondary ? 4 : 1);
                    default -> secondary ? dial.next() : dial.turn();
                };
                unit.replace(server, next);
                actor.sendOverlayMessage(text("set", mode(next.side()), next.limit(), next.release(), next.page() + 1));
            } else {
                actor.sendOverlayMessage(unit.diagnosis(server));
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof DeviationRelayEntity unit ? unit.strength() : 0;
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }

    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction side) {
        return side != null && side.getAxis() == state.getValue(FACING).getAxis();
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
