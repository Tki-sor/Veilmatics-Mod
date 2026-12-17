package io.github.tki_sor.veilmatics.server;

import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/// A detachable fibre deck. Only the intake directly above the saw has a throat.
public final class PulpScreenBlock extends PipeBlock implements PowerProbeItem.LocalReadout {
    public PulpScreenBlock(Properties properties) {
        super(10f, properties.noOcclusion());
        var isolated = defaultBlockState();
        for (var side : FluidPipeBlock.SIDES) isolated = isolated.setValue(PROPERTY_BY_DIRECTION.get(side), false);
        registerDefaultState(isolated);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DOWN, UP, NORTH, SOUTH, WEST, EAST);
    }

    static boolean joins(@Nullable BlockState state, Direction face) {
        return state != null && (state.getBlock() instanceof PulpScreenBlock
                || face == Direction.DOWN && state.getBlock() instanceof TimberMillBlock);
    }

    public static BlockState connections(Level level, BlockPos pos, BlockState state) {
        return fitted(state, at -> PowerCableBlock.loaded(level, at), pos);
    }

    static BlockState fitted(BlockState state, Function<BlockPos, @Nullable BlockState> blocks, BlockPos pos) {
        for (var side : FluidPipeBlock.SIDES)
            state = state.setValue(PROPERTY_BY_DIRECTION.get(side), joins(blocks.apply(pos.relative(side)), side));
        return state;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return connections(context.getLevel(), context.getClickedPos(), defaultBlockState());
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                               Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        return state.setValue(PROPERTY_BY_DIRECTION.get(side), joins(neighbor, side));
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return transform(state, rotation::rotate);
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return transform(state, mirror::mirror);
    }

    private static BlockState transform(BlockState state, UnaryOperator<Direction> turn) {
        var result = state;
        for (var side : Direction.Plane.HORIZONTAL)
            result = result.setValue(PROPERTY_BY_DIRECTION.get(turn.apply(side)), state.getValue(PROPERTY_BY_DIRECTION.get(side)));
        return result;
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel && !old.is(this)) TimberMillBlock.CROWN.changed(level, pos);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        TimberMillBlock.CROWN.changed(level, pos);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && MachinePorts.permitted(actor, actor.level(), pos))
            player.sendOverlayMessage(readStatus(actor.level(), pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        int count = TimberMillBlock.screens(level, pos);
        return count == -3 && TimberMillBlock.CROWN.read(level, pos).status() == PlantShape.Status.UNBOUND
                ? Component.translatable("status.veilmatics.pulp_screen.loose") : TimberMillBlock.reading(count);
    }
}
