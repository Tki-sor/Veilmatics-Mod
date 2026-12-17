package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.VaneWindow;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Rotor sight glass, clamped to one metering plane at a real port. FACING points toward the pipe,
/// not down the line. It never becomes a sink, a storage chamber, or a fluid bridge.
public final class FlowVaneBlock extends PipePickupBlock {
    private static final Map<Direction, VoxelShape> SHAPE = Shapes.rotateAll(Shapes.or(
            box(4.5, 5.5, 0, 11.5, 10.5, 1.5), box(1.7, 1.7, 1.5, 14.3, 14.3, 5),
            box(2.3, 2.3, 5, 13.7, 13.7, 7.6)));

    public FlowVaneBlock(Properties properties) {
        super(properties);
    }
    @Override public FlowVane newBlockEntity(BlockPos pos, BlockState state) {
        return new FlowVane(pos, state);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE.get(state.getValue(FACING));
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
        return LoomGauge.label(level, pos, state, TransportBlockEntity.present(level, pos) instanceof FlowVane meter
                ? meter.reading(level) : text("absent"));
    }
}
