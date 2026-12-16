package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/// An instrument take-off, not a wire. Every gearbox has exactly one
/// enamelled input. Its other faces can feed any number of onward shafts
/// or display heads. No ticking block entity, retained or wireless copy.
public final class IndicatorRodBlock extends PipeBlock implements PowerProbeItem.LocalReadout {
    public static final int LIMIT = 16;
    public static final EnumProperty<Direction> IN = BlockStateProperties.FACING;
    public static final BooleanProperty ENGAGED = BlockStateProperties.ENABLED;
    private static final Direction[] SIDES = Direction.values();

    public IndicatorRodBlock(Properties settings) {
        super(4F, settings);
        var state = defaultBlockState().setValue(IN, Direction.NORTH).setValue(ENGAGED, true);
        for (var side : SIDES) state = state.setValue(PROPERTY_BY_DIRECTION.get(side), side == Direction.NORTH);
        registerDefaultState(state);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(IN, ENGAGED, DOWN, UP, NORTH, SOUTH, WEST, EAST);
    }

    public static boolean accepts(BlockState base) {
        // A head is always the last element. Do not chain 4 heads, 16 rods,
        // 4 more heads to sidestep the mechanical length limit.
        return !base.is(ContentRegistry.FLAP_BOARD.get()) && FlapBoardBlock.accepts(base);
    }

    private static boolean output(Direction side, BlockState neighbor) {
        if (neighbor.getBlock() instanceof DeviationRelayBlock)
            return side.getAxis() == neighbor.getValue(DeviationRelayBlock.FACING).getClockWise().getAxis();
        return (neighbor.getBlock() instanceof IndicatorRodBlock || neighbor.getBlock() instanceof FlapBoardBlock)
                && neighbor.getValue(BlockStateProperties.FACING) == side.getOpposite();
    }

    private static BlockState aim(Level level, BlockPos pos, BlockState state, Direction source) {
        state = state.setValue(IN, source);
        for (var side : SIDES) {
            var neighbor = PowerCableBlock.loaded(level, pos.relative(side));
            state = state.setValue(PROPERTY_BY_DIRECTION.get(side),
                    source == side || neighbor != null && output(side, neighbor));
        }
        return state;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return aim(context.getLevel(), context.getClickedPos(), defaultBlockState(),
                context.getClickedFace().getOpposite());
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                                BlockPos pos, Direction face, BlockPos other, BlockState neighbor,
                                                RandomSource random) {
        return state.setValue(PROPERTY_BY_DIRECTION.get(face), face == state.getValue(IN) || output(face, neighbor));
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return transform(state, rotation::rotate);
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return transform(state, mirror::mirror);
    }

    private static BlockState transform(BlockState state, UnaryOperator<Direction> transform) {
        var result = state.setValue(IN, transform.apply(state.getValue(IN)));
        for (var side : Direction.Plane.HORIZONTAL) {
            result = result.setValue(PROPERTY_BY_DIRECTION.get(transform.apply(side)),
                    state.getValue(PROPERTY_BY_DIRECTION.get(side)));
        }
        return result;
    }

    /// Trace only along the input faces and stop at the first missing
    /// coupling. Crossings never merge by mere proximity.
    enum End { METER, GAP, OPEN, ASLEEP, LIMIT, LOOP }

    record Run(End end, int rods, BlockPos position, BlockState source) {
        boolean ready() { return end == End.METER; }

        Component describe() {
            return switch (end) {
                case METER -> text("end", source.getBlock().getName(), rods, LIMIT);
                case GAP -> text("gap", rods);
                case OPEN -> text("clutch", rods);
                case ASLEEP -> text("sleep", rods);
                case LIMIT -> text("limit", LIMIT);
                case LOOP -> text("loop", rods);
            };
        }
    }

    static Run follow(ServerLevel server, BlockPos start, BlockState first) {
        var cursor = start.mutable();
        var state = first;
        int n = 0;
        long[] path = new long[LIMIT];
        while (state.getBlock() instanceof IndicatorRodBlock) {
            long here = cursor.asLong();
            for (int i = 0; i < n; ++i)
                if (path[i] == here) return new Run(End.LOOP, n, start, first);
            if (n == LIMIT) return new Run(End.LIMIT, n, start, first);
            path[n++] = here;
            if (!state.getValue(ENGAGED)) return new Run(End.OPEN, n, start, first);
            cursor.move(state.getValue(IN));
            if (!PowerCableBlock.activePosition(server, cursor)) return new Run(End.ASLEEP, n, start, first);
            var next = PowerCableBlock.loaded(server, cursor);
            if (next == null) return new Run(End.ASLEEP, n, start, first);
            state = next;
        }
        return accepts(state) ? new Run(End.METER, n, cursor.immutable(), state)
                : new Run(End.GAP, n, start, first);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("status.veilmatics.indicator_rod." + key, args);
    }

    public static Component glance(BlockState state) {
        var side = Component.translatable("factory.veilmatics.side." + state.getValue(IN).getSerializedName());
        return text(state.getValue(ENGAGED) ? "in" : "pause", side);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!PowerCableBlock.activePosition(level, pos)) return text("sleep", 0);
        return text("path", glance(state), follow(level, pos, state).describe());
    }

    /// A disconnected clutch does not forget which machine it followed.
    /// Prefer fitted inputs; taps that lead straight back are not sources.
    private static Direction nextInput(ServerLevel level, BlockPos pos, Direction before, Direction touched) {
        for (int step = 1; step <= SIDES.length; step++) {
            var side = SIDES[(before.ordinal() + step) % SIDES.length];
            var base = PowerCableBlock.loaded(level, pos.relative(side));
            if (base != null && accepts(base) && !output(side, base)) return side;
        }
        return touched;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!hit.getBlockPos().equals(pos)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer worker) {
            if (!MachinePorts.permitted(worker, server, pos) || server.getBlockState(pos) != state)
                return InteractionResult.FAIL;
            var next = worker.isSecondaryUseActive() ? state.cycle(ENGAGED) :
                    aim(level, pos, state, nextInput(server, pos, state.getValue(IN), hit.getDirection()));
            if (next != state && !server.setBlockAndUpdate(pos, next)) return InteractionResult.FAIL;
            worker.sendOverlayMessage(readStatus(server, pos, next));
        }
        return InteractionResult.SUCCESS;
    }
}
