package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.simulation.TankLink.*;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.TowerHead;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A removable balance tap. Two existing tanks keep their own volumes,
/// reserve settings, rain collectors and sockets. Clipping this to an ordinary
/// horizontal pipe enables a short, gravity-only transfer between the first
/// pair of feet. It never merges inventories or changes the pipe graph.
public final class EqualizingValveBlock extends Block implements PipeFitting.Support, PowerProbeItem.LocalReadout {
    public enum Mode implements StringRepresentable {
        UNPAIRED, SHUT, PAUSED, LEVEL, LIMIT, DUPLICATE, NORTH, SOUTH, WEST, EAST;
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
        static Mode toward(Direction side) {
            return switch (side) {
                case NORTH -> NORTH;
                case SOUTH -> SOUTH;
                case WEST -> WEST;
                case EAST -> EAST;
                default -> throw new IllegalArgumentException("No vertical equalizer");
            };
        }
        boolean flowing() { return ordinal() >= NORTH.ordinal(); }
    }

    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final EnumProperty<Mode> MODE = EnumProperty.create("balance", Mode.class);
    public static final EnumProperty<PipeStandBlock.Seat> SEAT = PipeStandBlock.SEAT;
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateAll(Shapes.or(
            box(4.5, 5.5, 0, 11.5, 10.5, 1.5), box(1, 2, 1.5, 15, 14, 5.25),
            box(1.5, 3, 5.25, 14.5, 13, 7.25), box(5, 5, 7.25, 11, 11, 8.5)));

    public EqualizingValveBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.DOWN)
                .setValue(SEAT, PipeStandBlock.Seat.NONE).setValue(MODE, Mode.UNPAIRED));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SEAT, MODE);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(state.getValue(FACING));
    }
    static BlockState dry(BlockState state) {
        return state.setValue(MODE, state.getValue(MODE) == Mode.SHUT ? Mode.SHUT : Mode.UNPAIRED);
    }
    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return dry(state.setValue(FACING, turn.rotate(state.getValue(FACING))));
    }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return dry(state.setValue(FACING, mirror.mirror(state.getValue(FACING))));
    }

    static @Nullable BlockState active(ServerLevel level, BlockPos pos) {
        return PowerCableBlock.activePosition(level, pos) ? PowerCableBlock.loaded(level, pos) : null;
    }

    private static boolean through(@Nullable BlockState state, Direction face) {
        return state != null && state.getBlock() instanceof FluidPipeBlock
                && FluidPipeBlock.coupled(state, face) && state.getValue(FluidPipeBlock.JOINT).passes(face);
    }

    static boolean bore(@Nullable BlockState state, Direction from, Direction to) {
        return through(state, from) && through(state, to);
    }

    /// A four-way crossing is ambiguous. A tee is fine: take only its
    /// through leg, never the side outlet to a boiler or another gauge.
    private static @Nullable Direction positive(@Nullable BlockState pipe) {
        boolean x = bore(pipe, Direction.WEST, Direction.EAST);
        boolean z = bore(pipe, Direction.NORTH, Direction.SOUTH);
        return x == z ? null : x ? Direction.EAST : Direction.SOUTH;
    }

    private record Foot(ProcessBuffer cell, Side side) {
        static @Nullable Foot of(ServerLevel level, BlockPos pos, BlockState state, Direction back) {
            if (!(state.getBlock() instanceof SurgeTankBlock) || !FluidPipeBlock.inlet(level, pos, state, back))
                return null;
            var cell = ProcessBuffer.get(level, pos, false);
            if (cell == null || cell.isRemoved()) return null;
            var stack = cell.column(level);
            int total = stack == null ? cell.waterMb() : stack.volume();
            int capacity = stack == null ? TowerHead.BASE_MB : stack.capacity();
            return new Foot(cell, new Side(total, capacity, ProcessBuffer.valve(level, pos).floorMb()));
        }
        BlockPos pos() { return cell.getBlockPos(); }
    }

    /// Follow a straight gallery to its first tank or capped elbow. Both
    /// ends must sit at the same elevation, on the side or facing downward.
    private static @Nullable Foot scan(ServerLevel level, BlockPos at, Direction along) {
        Direction back = along.getOpposite();
        for (int i = 1; i < MAX_SPAN; i++) {
            at = at.relative(along);
            var tile = active(level, at);
            if (tile == null) return null;
            if (tile.getBlock() instanceof SurgeTankBlock) return Foot.of(level, at, tile, back);
            if (!through(tile, back)) return null;
            if (through(tile, Direction.UP)) {
                for (int h = 1; h <= MAX_DROP; h++) {
                    var next = at.above(h);
                    var above = active(level, next);
                    if (above == null) return null;
                    if (above.getBlock() instanceof SurgeTankBlock)
                        return Foot.of(level, next, above, Direction.DOWN);
                    if (!bore(above, Direction.DOWN, Direction.UP)) return null;
                }
                return null;
            }
            if (!through(tile, along)) return null;
        }
        return null;
    }

    /// Exactly one mounted clip on this run. Multiple devices must not
    /// multiply the rated bore, nor override a deliberately closed clip.
    private static boolean single(ServerLevel level, BlockPos pos, BlockPos start, Direction along, int width) {
        for (int i = 1; i < width; i++) {
            var at = start.relative(along, i);
            for (Direction face : FluidPipeBlock.SIDES) {
                if (face.getAxis() == along.getAxis()) continue;
                var next = at.relative(face);
                if (next.equals(pos)) continue;
                var state = PowerCableBlock.loaded(level, next);
                if (state == null || state.getBlock() instanceof EqualizingValveBlock &&
                        state.getValue(FACING) == face.getOpposite()) return false;
            }
        }
        return true;
    }

    private record Reading(Mode mode, @Nullable Direction axis, int a, int b) {
        Reading(Mode mode) { this(mode, null, 0, 0); }
        Component text() {
            var message = Component.translatable("status.veilmatics.equalizing_valve." +
                    (mode.flowing() ? "moving" : mode.getSerializedName()));
            if (axis == null) return message;
            return Component.translatable("status.veilmatics.equalizing_valve.glasses",
                    label(axis.getOpposite()), EngineeringUnits.volume(a),
                    label(axis), EngineeringUnits.volume(b), message);
        }
        private static Component label(Direction d) {
            return Component.translatable("factory.veilmatics.side." + d.getSerializedName());
        }
    }

    private static Reading inspect(ServerLevel level, BlockPos pos, BlockState state, boolean pay) {
        if (state.getValue(MODE) == Mode.SHUT) return new Reading(Mode.SHUT);
        if (!level.isAreaLoaded(pos, 1) || level.hasNeighborSignal(pos)) return new Reading(Mode.PAUSED);
        Direction mount = state.getValue(FACING);
        BlockPos at = pos.relative(mount);
        var tube = active(level, at);
        Direction along = positive(tube);
        if (along == null || along.getAxis() == mount.getAxis() || through(tube, Direction.UP))
            return new Reading(Mode.UNPAIRED);
        var a = scan(level, at, along.getOpposite());
        var b = scan(level, at, along);
        if (a == null || b == null || a.pos().getY() != b.pos().getY()) return new Reading(Mode.UNPAIRED);
        int span = a.pos().distManhattan(b.pos());
        int drop = a.pos().getY() - at.getY();
        if (span > MAX_SPAN) return new Reading(Mode.UNPAIRED);
        int left = a.side.volume(), right = b.side.volume();
        if (SurgeTankBlock.paused(level, a.pos()) || SurgeTankBlock.paused(level, b.pos()))
            return new Reading(Mode.PAUSED, along, left, right);
        int order = stroke(a.side, b.side, drop > 0);
        if (order == 0) return new Reading(Math.abs(left - right) <= 1 ? Mode.LEVEL : Mode.LIMIT, along, left, right);
        if (!single(level, pos, a.pos().below(drop), along, span))
            return new Reading(Mode.DUPLICATE, along, left, right);
        var source = order > 0 ? a : b;
        var dest = order > 0 ? b : a;
        Direction way = order > 0 ? along : along.getOpposite();
        if (pay && !FluidLine.equalize(level, source.cell, dest.cell, way, drop, Math.abs(order)))
            return new Reading(Mode.PAUSED, along, left, right);
        return new Reading(Mode.toward(way), along, left - (pay ? order : 0), right + (pay ? order : 0));
    }

    /// Package scope for in-world hydraulic commissioning. Only a scheduled
    /// server pulse invokes this in gameplay. No per-tick block entity or
    /// globally ticking pressure network is needed.
    static Mode pulse(ServerLevel level, BlockPos pos, BlockState state) {
        return inspect(level, pos, state, true).mode;
    }

    private static BlockState fit(BlockGetter level, BlockPos at, BlockState pipe, Direction toward, BlockState state) {
        var seat = pipe.getBlock() instanceof FluidPipeBlock ? PipeStandBlock.shoe(level, at, pipe, toward)
                : PipeStandBlock.Seat.NONE;
        return state.setValue(SEAT, seat);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        var toward = ctx.getClickedFace().getOpposite();
        var at = ctx.getClickedPos().relative(toward);
        var tube = ctx.getLevel().getBlockState(at);
        if (!(tube.getBlock() instanceof FluidPipeBlock)) toward = toward.getOpposite();
        var shell = defaultBlockState().setValue(FACING, toward);
        return fit(ctx.getLevel(), at, tube, toward, shell);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState before, boolean moved) {
        super.onPlace(state, level, pos, before, moved);
        if (!level.isClientSide() && (!before.is(this) || before.getValue(FACING) != state.getValue(FACING)))
            level.scheduleTick(pos, this, 1);
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader world, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        if (side != state.getValue(FACING)) return state;
        ticks.scheduleTick(pos, this, 1);
        return fit(world, other, neighbor, side, state);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Direction toward = state.getValue(FACING);
        BlockPos at = pos.relative(toward);
        var pipe = active(level, at);
        if (pipe == null) {
            level.scheduleTick(pos, this, PERIOD);
            return;
        }
        var actual = fit(level, at, pipe, toward, state);
        if (state.getValue(MODE) != Mode.SHUT) {
            // An adjacent edit can wake the shoe early. Keep one fixed slot
            // per half second, irrespective of the number of neighbor events.
            int wait = (int) Math.floorMod(pos.asLong() - level.getGameTime(), (long) PERIOD);
            if (!(pipe.getBlock() instanceof FluidPipeBlock)) actual = actual.setValue(MODE, Mode.UNPAIRED);
            else {
                if (wait == 0) actual = actual.setValue(MODE, pulse(level, pos, state));
                level.scheduleTick(pos, this, wait > 0 ? wait : PERIOD);
            }
        }
        if (actual != state && level.getBlockState(pos) == state) level.setBlock(pos, actual, UPDATE_CLIENTS);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            if (!MachinePorts.permitted(actor, server, pos)) return InteractionResult.FAIL;
            var mode = state.getValue(MODE) == Mode.SHUT ? Mode.UNPAIRED : Mode.SHUT;
            var changed = state.setValue(MODE, mode);
            if (!server.setBlock(pos, changed, UPDATE_CLIENTS)) return InteractionResult.FAIL;
            if (mode != Mode.SHUT) server.scheduleTick(pos, this, 1);
            actor.sendOverlayMessage(readStatus(server, pos, changed));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return inspect(level, pos, state, false).text();
    }
}
