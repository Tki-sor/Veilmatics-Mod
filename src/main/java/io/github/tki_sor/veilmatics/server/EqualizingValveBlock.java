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
        public Component label() {
            return Component.translatable("status.veilmatics.equalizing_valve." +
                    (flowing() ? "moving" : getSerializedName()));
        }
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

    static boolean through(@Nullable BlockState state, Direction face) {
        return state != null && state.getBlock() instanceof FluidPipeBlock
                && FluidPipeBlock.coupled(state, face) && state.getValue(FluidPipeBlock.JOINT).passes(face);
    }

    static boolean bore(@Nullable BlockState state, Direction from, Direction to) {
        return through(state, from) && through(state, to);
    }

    private record Foot(ProcessBuffer cell, Side side) {
        static @Nullable Foot of(ServerLevel level, BlockPos pos, Direction back) {
            var state = active(level, pos);
            if (state == null) return null;
            if (state.getBlock() instanceof CisternValveBlock) {
                var owner = CisternValveBlock.service(level, pos, back, state.getValue(CisternValveBlock.OUTLET));
                if (owner == null) return null;
                pos = owner;
                state = active(level, pos);
                if (state == null || !(state.getBlock() instanceof SurgeTankBlock)) return null;
            } else if (!(state.getBlock() instanceof SurgeTankBlock)
                    || !FluidPipeBlock.inlet(level, pos, state, back)) return null;
            var cell = ProcessBuffer.get(level, pos, false);
            if (cell == null || cell.isRemoved()) return null;
            var stack = cell.column(level);
            int total = stack == null ? cell.waterMb() : stack.volume();
            int capacity = stack == null ? TowerHead.BASE_MB : stack.capacity();
            return new Foot(cell, new Side(total, capacity, ProcessBuffer.valve(level, pos).floorMb()));
        }
        BlockPos pos() { return cell.getBlockPos(); }
    }

    private record Reading(Mode mode, @Nullable Direction axis, int a, int b) {
        Reading(Mode mode) { this(mode, null, 0, 0); }
        Component text() {
            var message = mode.label();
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
        var route = EqualizerRoute.survey(level, pos, state.getValue(FACING));
        if (!route.joined()) return new Reading(switch (route.fault()) {
            case DUPLICATE -> Mode.DUPLICATE;
            case UNLOADED -> Mode.PAUSED;
            default -> Mode.UNPAIRED;
        });
        Direction along = route.along();
        int drop = route.drop();
        var a = Foot.of(level, route.first().pos(), drop == 0 ? along : Direction.DOWN);
        var b = Foot.of(level, route.second().pos(), drop == 0 ? along.getOpposite() : Direction.DOWN);
        if (a == null || b == null || a.cell == b.cell || a.pos().getY() != b.pos().getY())
            return new Reading(Mode.UNPAIRED);
        int left = a.side.volume(), right = b.side.volume();
        if (SurgeTankBlock.paused(level, a.pos()) || SurgeTankBlock.paused(level, b.pos()))
            return new Reading(Mode.PAUSED, along, left, right);
        int order = stroke(a.side, b.side, drop > 0);
        if (order == 0) return new Reading(Math.abs(left - right) <= 1 ? Mode.LEVEL : Mode.LIMIT, along, left, right);
        var source = order > 0 ? a : b;
        var dest = order > 0 ? b : a;
        Direction way = order > 0 ? along : along.getOpposite();
        var start = (order > 0 ? route.first() : route.second()).pos();
        var end = (order > 0 ? route.second() : route.first()).pos();
        if (pay && !FluidLine.equalize(level, source.cell, dest.cell, start, end, way, drop, Math.abs(order)))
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
        if (!(tube.getBlock() instanceof FluidPipeBlock || Conduits.is(tube))) {
            toward = toward.getOpposite();
            at = ctx.getClickedPos().relative(toward);
            tube = PowerCableBlock.loaded(ctx.getLevel(), at);
        }
        var shell = defaultBlockState().setValue(FACING, toward);
        return tube == null ? shell : fit(ctx.getLevel(), at, tube, toward, shell);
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
            if (state.getValue(MODE).flowing()) level.setBlock(pos, state.setValue(MODE, Mode.PAUSED), UPDATE_CLIENTS);
            level.scheduleTick(pos, this, PERIOD);
            return;
        }
        var actual = fit(level, at, pipe, toward, state);
        if (state.getValue(MODE) != Mode.SHUT) {
            // An adjacent edit can wake the shoe early. Keep one fixed slot
            // per half second, irrespective of the number of neighbor events.
            int wait = (int) Math.floorMod(pos.asLong() - level.getGameTime(), (long) PERIOD);
            if (!(pipe.getBlock() instanceof FluidPipeBlock || Conduits.is(pipe)))
                actual = actual.setValue(MODE, Mode.UNPAIRED);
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
