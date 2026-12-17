package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PowerWindow;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A straight or corner of the annealing table. Only the outlet can hold
/// paid sheets; idle and intermediate lengths never tick.
public final class AnnealingRollBlock extends Block implements ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape CASE = Shapes.or(
            Block.box(1, 0, 1, 15, 4, 15), Block.box(0, 4, 0, 16, 7, 16));

    public AnnealingRollBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return CASE;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    static void wake(ServerLevel level, BlockPos pos) {
        var roll = ProcessBuffer.get(level, pos, false);
        if (roll != null && roll.getBlockState().getBlock() instanceof AnnealingRollBlock table
                && roll.hatch != null && roll.hatch.loadedProduct())
            level.scheduleTick(pos, table, PowerWindow.TICKS);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var roll = ProcessBuffer.get(level, pos, false);
        if (roll == null || roll.hatch == null || roll.getBlockState() != state) return;
        if (level.isAreaLoaded(pos, 1)) roll.hatch.flush(level);
        wake(level, pos);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            if (player.isSecondaryUseActive() && MachinePorts.permitted(actor, server, pos)
                    && server.getBlockState(pos) == state) {
                var turn = rotate(state, Rotation.CLOCKWISE_90);
                if (server.setBlockAndUpdate(pos, turn)) wake(server, pos);
            } else actor.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var roll = ProcessBuffer.get(level, pos, false);
        var key = "status.veilmatics.annealing_roll.";
        if (roll != null && roll.hatch != null && roll.hatch.loadedProduct()) return Component.translatable(key + "queued");
        return Component.translatable(key + (level.hasNeighborSignal(pos) ? "pause" : "turn"));
    }
}
