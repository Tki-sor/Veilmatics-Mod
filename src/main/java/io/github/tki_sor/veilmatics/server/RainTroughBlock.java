package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.RainDeck;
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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Dry tiles have no ticker or entity. A narrow blue ribbon is conveyed
/// runoff; a beaded sheet additionally caught rain on this tile.
public final class RainTroughBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty ROUTE = IntegerProperty.create("route", 0, 2);
    public static final IntegerProperty JOINS = IntegerProperty.create("joins", 0, 7);
    private static final VoxelShape SHAPE = box(0, 3, 0, 16, 8, 16);

    public RainTroughBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(ROUTE, 0).setValue(JOINS, 0));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ROUTE, JOINS);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var face = context.getClickedFace();
        return defaultBlockState().setValue(FACING,
                face.getAxis().isHorizontal() ? face.getOpposite() : context.getHorizontalDirection());
    }
    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState state, Mirror turn) {
        return state.setValue(FACING, turn.mirror(state.getValue(FACING)));
    }

    static void film(ServerLevel level, BlockPos pos, int route, int inlets) {
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null || !(state.getBlock() instanceof RainTroughBlock)) return;
        if (state.getValue(ROUTE) == route && state.getValue(JOINS) == inlets) return;
        level.setBlock(pos, state.setValue(ROUTE, route).setValue(JOINS, inlets), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /// Track the whole path's envelope. A pipe that detours beyond the roof
    /// then re-enters near the outlet does not receive a second collection area.
    static @Nullable BlockPos drain(ServerLevel level, BlockPos origin) {
        var at = origin;
        int left = origin.getX(), right = left, near = origin.getZ(), far = near;
        for (int i = 0; i < RainDeck.AREA; i++) {
            var state = PowerCableBlock.loaded(level, at);
            if (state == null) return null;
            if (state.getBlock() instanceof RainCrownBlock) {
                return at.getX() - left <= RainDeck.REACH && right - at.getX() <= RainDeck.REACH
                        && at.getZ() - near <= RainDeck.REACH && far - at.getZ() <= RainDeck.REACH ? at : null;
            }
            if (!(state.getBlock() instanceof RainTroughBlock)) return null;
            at = at.relative(state.getValue(FACING));
            left = Math.min(left, at.getX());
            right = Math.max(right, at.getX());
            near = Math.min(near, at.getZ());
            far = Math.max(far, at.getZ());
            if (right - left >= RainDeck.SIDE || far - near >= RainDeck.SIDE) return null;
        }
        return null;
    }

    /// Any outlet edit propagates back through the branch as a dry edge.
    /// A closed loop terminates on its first already-dry tile.
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                                BlockPos pos, Direction side, BlockPos neighbor, BlockState other,
                                                RandomSource random) {
        if (state.getValue(ROUTE) == 0 || side.getAxis().isVertical()) return state;
        var down = state.getValue(FACING);
        if (side == down) return state.setValue(ROUTE, 0).setValue(JOINS, 0);
        if (other.is(this) && other.getValue(FACING) == side.getOpposite() && other.getValue(ROUTE) != 0)
            return state;
        int mask = side == down.getOpposite() ? 4 : side == down.getClockWise() ? 2 : 1;
        return state.setValue(JOINS, state.getValue(JOINS) & ~mask);
    }

    /// Fallback for a wet chunk reloaded after its neighbour was removed.
    @Override protected boolean isRandomlyTicking(BlockState state) { return state.getValue(ROUTE) != 0; }
    @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var outlet = drain(level, pos);
        if (outlet == null || level.getBlockState(outlet).getValue(RainCrownBlock.FLOW) == 0) film(level, pos, 0, 0);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                          Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            if (actor.isSecondaryUseActive()) {
                if (!MachinePorts.permitted(actor, server, pos)) return InteractionResult.FAIL;
                state = state.setValue(FACING, state.getValue(FACING).getClockWise()).setValue(ROUTE, 0).setValue(JOINS, 0);
                server.setBlockAndUpdate(pos, state);
            }
            actor.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }
    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var outlet = drain(level, pos);
        if (outlet == null) return Component.translatable(RainCrownBlock.KEY + "broken", RainDeck.REACH);
        var crown = level.getBlockState(outlet);
        return ((RainCrownBlock) crown.getBlock()).readStatus(level, outlet, crown);
    }
}
