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

    public enum End { CROWN, GAP, LOOP, LIMIT, UNSEEN }

    /// A run describes the actual spouts, not a flow measurement. Fewer
    /// than 26 horizontal hops fit in a single long, even on a long spiral.
    public record Run(End end, BlockPos at, long turns, int length) {
        public Direction step(int index) {
            java.util.Objects.checkIndex(index, length);
            return Direction.from2DDataValue((int)(turns >>> (2 * index)) & 3);
        }
    }

    /// Track the full envelope; returning to the crown by way of a distant
    /// detour must not earn another roof. Until that check rejects a run,
    /// the bounding box is at most SIDE across, so positions modulo SIDE
    /// are unique. A single bitset therefore detects loops even at x/z < 0.
    public static Run trace(Level level, BlockPos origin) {
        var at = origin;
        int left = origin.getX(), right = left, near = origin.getZ(), far = near;
        int seen = 0, length = 0;
        long turns = 0;
        while (true) {
            int bit = 1 << (Math.floorMod(at.getX(), RainDeck.SIDE)
                    + Math.floorMod(at.getZ(), RainDeck.SIDE) * RainDeck.SIDE);
            if ((seen & bit) != 0) return new Run(End.LOOP, at, turns, length);
            seen |= bit;
            var state = PowerCableBlock.loaded(level, at);
            if (state == null) return new Run(End.UNSEEN, at, turns, length);
            if (state.getBlock() instanceof RainCrownBlock) {
                boolean legal = at.getX() - left <= RainDeck.REACH && right - at.getX() <= RainDeck.REACH
                        && at.getZ() - near <= RainDeck.REACH && far - at.getZ() <= RainDeck.REACH;
                return new Run(legal ? End.CROWN : End.LIMIT, at, turns, length);
            }
            if (!(state.getBlock() instanceof RainTroughBlock)) return new Run(End.GAP, at, turns, length);
            var side = state.getValue(FACING);
            turns |= (long)side.get2DDataValue() << (2 * length++);
            at = at.relative(side);
            left = Math.min(left, at.getX());
            right = Math.max(right, at.getX());
            near = Math.min(near, at.getZ());
            far = Math.max(far, at.getZ());
            if (right - left >= RainDeck.SIDE || far - near >= RainDeck.SIDE)
                return new Run(End.LIMIT, at, turns, length);
        }
    }

    static @Nullable BlockPos drain(ServerLevel level, BlockPos origin) {
        var run = trace(level, origin);
        return run.end == End.CROWN ? run.at : null;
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
        var run = trace(level, pos);
        return switch (run.end) {
            case CROWN -> {
                var crown = level.getBlockState(run.at);
                yield ((RainCrownBlock)crown.getBlock()).readStatus(level, run.at, crown);
            }
            case LOOP -> Component.translatable(RainCrownBlock.KEY + "loop");
            case UNSEEN -> Component.translatable(RainCrownBlock.KEY + "unseen");
            case GAP -> Component.translatable(RainCrownBlock.KEY + "gap", run.length);
            case LIMIT -> Component.translatable(RainCrownBlock.KEY + "broken", RainDeck.REACH);
        };
    }
}
