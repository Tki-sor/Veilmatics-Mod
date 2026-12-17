package io.github.tki_sor.veilmatics.server;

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

/// The socket directly powers the attached valve; only the outer
/// terminal drives dust. A bare tee reads as a non-invasive instrument.
public final class SplitYokeBlock extends PipePickupBlock {
    private static final Map<Direction, VoxelShape> SHAPE = Shapes.rotateAll(Shapes.or(
            box(4.5, 5.5, 0, 11.5, 10.5, 1.5), box(1.35, 2.4, 1.5, 14.65, 13.6, 5),
            box(1.4, 3.1, 5, 14.6, 12.9, 8.6)));

    public SplitYokeBlock(Properties properties) {
        super(properties);
    }
    @Override public SplitYoke newBlockEntity(BlockPos pos, BlockState state) {
        return new SplitYoke(pos, state);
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
        var seat = state.getValue(FACING);
        if (direction == seat.getOpposite()) {
            var next = pos.relative(seat);
            if (!(level instanceof Level world) || !world.hasChunkAt(next)
                    || !(level.getBlockState(next).getBlock() instanceof ShuttleValveBlock)) return 0;
        } else if (direction != seat) return 0;
        return ownSignal(state, level, pos);
    }
    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return direction == state.getValue(FACING) ? ownSignal(state,level,pos) : 0;
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof SplitYoke meter ? meter.signal() : 0;
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        ComparatorOutput.updateTransport(level, pos, this);
        if (state.getValue(POWERED)) {
            FlowVaneBlock.notifyTerminal(level, pos, state);
            var seat = pos.relative(state.getValue(FACING));
            if (level.isLoaded(seat)) level.neighborChanged(seat, this, null);
        }
    }

    public static Component text(String key, Object... args) {
        return Component.translatable("status.veilmatics.split_yoke." + key, args);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            if (!hit.getBlockPos().equals(pos) || !MachinePorts.permitted(actor, server, pos)
                    || !(TransportBlockEntity.present(server, pos) instanceof SplitYoke meter)
                    || meter.getBlockState() != state) return InteractionResult.FAIL;
            actor.sendOverlayMessage(meter.turn(server, actor.isSecondaryUseActive()));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return LoomGauge.label(level, pos, state, TransportBlockEntity.present(level, pos) instanceof SplitYoke meter
                ? meter.reading(level) : text("absent","1:1"));
    }
}
