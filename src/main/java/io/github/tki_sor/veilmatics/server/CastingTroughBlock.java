package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MachinePortsMenu.OutletWait;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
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

import java.util.function.Consumer;
import java.util.function.Function;

/// Open launders are part of a furnace pour, not containers or free-standing pipes.
/// The terminal casting basin holds the entire charge. No intermediate metal stacks,
/// block entities, per-tick traversal or break-time drops are needed along the run.
public final class CastingTroughBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final int MAX = 12;
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty INLETS = IntegerProperty.create("inlets", 0, 7);
    public static final IntegerProperty SPOUTS = IntegerProperty.create("spouts", 0, 7);
    private static final VoxelShape SHELL = box(0, 0, 0, 16, 10, 16);
    private static final int REAR = 1, LEFT = 2, RIGHT = 4;
    private static final Direction[] COMPASS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    public CastingTroughBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(INLETS, 0).setValue(SPOUTS,0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, INLETS, SPOUTS);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHELL;
    }

    private static BlockState lip(BlockState state, Direction side, @Nullable BlockState next) {
        var out = state.getValue(FACING);
        if (side == out || !side.getAxis().isHorizontal()) return state;
        int bit = side == out.getOpposite() ? REAR : side == out.getClockWise() ? RIGHT : LEFT;
        boolean open = next != null && (next.getBlock() instanceof BlastFoundryBlock || next.is(io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CASTING_TAP.get())
                || (next.getBlock() instanceof CastingTroughBlock || next.getBlock() instanceof CastingDiverterBlock)
                && next.getValue(FACING) == side.getOpposite());
        int mask = state.getValue(INLETS);
        boolean spout=next!=null && next.is(io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CASTING_TAP.get());
        int sockets=state.getValue(SPOUTS);
        return state.setValue(INLETS, open ? mask | bit : mask & ~bit).setValue(SPOUTS,spout?sockets|bit:sockets&~bit);
    }

    public static BlockState connected(Level level, BlockPos pos, BlockState state) {
        return connected(level, pos, state, p -> null);
    }

    static BlockState connected(Level level, BlockPos pos, BlockState state,
                                Function<BlockPos, @Nullable BlockState> planned) {
        for (var side : COMPASS) {
            var neighbor = pos.relative(side);
            var drawn = planned.apply(neighbor);
            state = lip(state, side, drawn != null ? drawn : PowerCableBlock.loaded(level, neighbor));
        }
        return state;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var side = context.getClickedFace();
        var pos = context.getClickedPos();
        var level = context.getLevel();
        var out = context.getHorizontalDirection();
        if (side.getAxis().isHorizontal()) {
            var base = PowerCableBlock.loaded(level, pos.relative(side.getOpposite()));
            if (base != null && base.getBlock() instanceof ContinuousCasterBlock) out = side.getOpposite();
            else if (base != null && (base.getBlock() instanceof BlastFoundryBlock || base.is(io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CASTING_TAP.get()) || base.is(this)
                    || base.getBlock() instanceof CastingDiverterBlock)) out = side;
        }
        return connected(level, pos, defaultBlockState().setValue(FACING, out));
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        return lip(state, side, neighbor);
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        int in = state.getValue(INLETS), spouts=state.getValue(SPOUTS);
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)))
                .setValue(INLETS, (in & REAR) | ((in & LEFT) << 1) | ((in & RIGHT) >> 1))
                .setValue(SPOUTS,(spouts & REAR) | ((spouts & LEFT) << 1) | ((spouts & RIGHT) >> 1));
    }

    /// Source faces point upstream. A one-block free fall must land on a
    /// straight receiving channel, never in an open vessel or on a corner.
    public record Section(BlockPos pos, Direction in, Direction out, boolean falls) {}
    public record Route(BlockPos end, Direction inlet, int length, @Nullable OutletWait failure) {}

    public static Route trace(Level level, BlockPos first, Direction entry, @Nullable Consumer<Section> path) {
        var at = first;
        var in = entry;
        var state = PowerCableBlock.loaded(level, at);
        for (int n = 0; n <= MAX; n++) {
            if (state == null || level instanceof ServerLevel server && !PowerCableBlock.activePosition(server, at))
                return new Route(at, in, n, OutletWait.UNLOADED);
            if (n > 0 && state.getBlock() instanceof ContinuousCasterBlock)
                return new Route(at, in, n, null);
            boolean tap = n == 0 && state.getBlock() instanceof CastingDiverterBlock;
            if (!tap && !(state.getBlock() instanceof CastingTroughBlock))
                return new Route(at, in, n, OutletWait.MISSING);
            var out = state.getValue(FACING);
            if (tap && out != in.getOpposite()) return new Route(at, in, n, OutletWait.FACE);
            if (out == in) return new Route(at, in, n, OutletWait.REVERSED);
            if (n == MAX) break;
            var next = at.relative(out);
            state = PowerCableBlock.loaded(level, next);
            boolean drop = state != null && state.isAir();
            if (drop) {
                next = next.below();
                state = PowerCableBlock.loaded(level, next);
                if (state != null && (!(state.getBlock() instanceof CastingTroughBlock) || state.getValue(FACING) != out
                        || (state.getValue(INLETS) & (LEFT | RIGHT)) != 0))
                    return new Route(next, out.getOpposite(), n + 1, OutletWait.MISSING);
            }
            if (path != null) path.accept(new Section(at.immutable(), in, out, drop));
            in = out.getOpposite();
            at = next;
        }
        return new Route(at, in, MAX + 1, OutletWait.INCOMPATIBLE);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var route = trace(level, pos, state.getValue(FACING).getOpposite(), null);
        if (route.length() > MAX) return Component.translatable("status.veilmatics.trough.limit", MAX);
        if (route.failure() != null) return Component.translatable(route.failure().label());
        var end = route.end();
        if (MachinePorts.resolve(level, end, level.getBlockState(end)).side(MachinePorts.Role.FEED) != route.inlet())
            return Component.translatable(OutletWait.FACE.label());
        return Component.translatable("status.veilmatics.trough.path", route.length(), pos.getY() - end.getY());
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server)
            actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    @FunctionalInterface
    public interface Listener {
        void poured(Level level, BlockPos first, Direction in, boolean copper, int count, boolean mould);
    }
    private static @Nullable Listener listener;
    public static void receiveOnClient(Listener handler) { listener = handler; }

    /// A single two-byte vanilla block event, only after a committed transfer.
    static void pour(ServerLevel level, BlockPos source, Direction exit, Item metal, int count, boolean hot) {
        if (!exit.getAxis().isHorizontal() || count <= 0
                || metal != Items.IRON_INGOT && metal != Items.COPPER_INGOT) return;
        var first = source.relative(exit);
        var state = PowerCableBlock.loaded(level, first);
        if (state == null || !(state.getBlock() instanceof CastingDiverterBlock)
                && (!hot || !(state.getBlock() instanceof CastingTroughBlock))) return;
        int side = exit == Direction.SOUTH ? 0 : exit == Direction.WEST ? 1 : exit == Direction.NORTH ? 2 : 3;
        int flags = side | (metal == Items.COPPER_INGOT ? 4 : 0) | (hot ? 0 : 8);
        level.blockEvent(first, state.getBlock(), flags, Math.min(count, 255));
    }

    @Override protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int type, int data) {
        return trigger(level, pos, type, data);
    }

    static boolean trigger(Level level, BlockPos pos, int type, int data) {
        if ((type & ~15) != 0 || data <= 0) return false;
        if (level.isClientSide() && listener != null)
            listener.poured(level, pos.immutable(), COMPASS[type & 3], (type & 4) != 0, data, (type & 8) != 0);
        return true;
    }
}
