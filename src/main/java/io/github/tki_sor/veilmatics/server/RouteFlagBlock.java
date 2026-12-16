package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.LineSemaphoreBlock.Flag;
import io.github.tki_sor.veilmatics.server.LineSemaphoreBlock.Watch;
import io.github.tki_sor.veilmatics.simulation.SightLane;
import java.util.Map;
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
import net.minecraft.world.level.block.BaseEntityBlock;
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
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A passive platform repeater, not a wireless query. It watches installed
/// line masts along a straight railing or the stringers of a service deck.
/// Each arm points in the actual direction of its selected stop.
public final class RouteFlagBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty ARMS = IntegerProperty.create("arms", 0, 3);
    private static final Map<Direction, VoxelShape> BODY = Shapes.rotateHorizontal(Shapes.or(
            box(1, 0, 4, 15, 6, 12), box(5, 6, 5, 11, 15.5, 11)));
    private static final Map<Direction, VoxelShape> FLAGS = Shapes.rotateHorizontal(Shapes.or(
            box(1, 0, 4, 15, 6, 12), box(5, 6, 5, 11, 15.5, 11), box(0, 6, 6, 16, 14, 10)));
    private static final Flag[] FLAGS_BY_VALUE = new Flag[16];
    static {
        for (var flag : Flag.values()) FLAGS_BY_VALUE[flag.signal()] = flag;
    }

    public RouteFlagBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(ARMS, 0).setValue(LineSemaphoreBlock.WATCH, Watch.FAULT));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ARMS, LineSemaphoreBlock.WATCH);
    }

    @Override public RouteFlagEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RouteFlagEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return FLAGS.get(state.getValue(FACING));
    }

    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                                      CollisionContext context) {
        return BODY.get(state.getValue(FACING));
    }

    public static int light(BlockState state) { return state.getValue(ARMS) == 0 ? 0 : 7; }

    public static boolean mount(BlockState state) {
        return state.is(ContentRegistry.SERVICE_DECK.get()) || state.is(ContentRegistry.GUARD_RAIL.get());
    }

    public static boolean carries(BlockState state, Direction.Axis axis) {
        return state.is(ContentRegistry.GUARD_RAIL.get())
                || state.is(ContentRegistry.SERVICE_DECK.get()) && state.getValue(ServiceDeckBlock.AXIS) == axis;
    }

    public static BlockState orient(Level level, BlockPos pos, BlockState state, Direction front) {
        var foot = pos.below();
        var carrier = PowerCableBlock.loaded(level, foot);
        if (carrier != null && mount(carrier)) {
            boolean other = carrier.is(ContentRegistry.SERVICE_DECK.get())
                    ? carrier.getValue(ServiceDeckBlock.AXIS) == front.getAxis()
                    : !continuation(level, foot, front.getClockWise())
                        && continuation(level, foot, front);
            if (other) front = front.getClockWise();
        }
        return state.setValue(FACING, front);
    }

    private static boolean continuation(Level level, BlockPos mount, Direction line) {
        var a = PowerCableBlock.loaded(level, mount.relative(line));
        var b = PowerCableBlock.loaded(level, mount.relative(line.getOpposite()));
        return a != null && (carries(a, line.getAxis()) || a.getBlock() instanceof LineSemaphoreBlock)
                || b != null && (carries(b, line.getAxis()) || b.getBlock() instanceof LineSemaphoreBlock);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return orient(context.getLevel(), context.getClickedPos(), defaultBlockState(),
                context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        int current = state.getValue(ARMS);
        return mirror == Mirror.NONE ? state : rotate(state, mirror.getRotation(state.getValue(FACING)))
                .setValue(ARMS, (current & 1) << 1 | (current >>> 1));
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(level, pos) instanceof RouteFlagEntity unit) unit.tick(level);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved) {
        if (level instanceof ServerLevel server && (!previous.is(this)
                || previous.getValue(FACING) != state.getValue(FACING))) server.scheduleTick(pos, this, 1);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("status.veilmatics.route_flag." + key, args);
    }

    private static Component direction(Direction side) {
        return Component.translatable("factory.veilmatics.side." + side.getSerializedName());
    }

    public static Component glance(BlockState state) {
        var mode = state.getValue(LineSemaphoreBlock.WATCH);
        var name = mode == Watch.QUIET ? text("follow") : Component.translatable(
                "status.veilmatics.line_semaphore.watch." + mode.getSerializedName());
        var right = state.getValue(FACING).getClockWise();
        return switch (state.getValue(ARMS)) {
            case 1 -> text("side", name, direction(right.getOpposite()));
            case 2 -> text("side", name, direction(right));
            case 3 -> text("both", name);
            default -> name;
        };
    }

    public static Flag cause(SightLane.Face face) {
        var flag = FLAGS_BY_VALUE[face.lamp() & 15];
        return flag == null ? Flag.DARK : flag;
    }

    public static Direction branch(Direction bearing, int socket) {
        return switch (socket) {
            case SightLane.TOP -> Direction.UP;
            case SightLane.UNDER -> Direction.DOWN;
            case SightLane.PORT -> bearing.getCounterClockWise();
            case SightLane.STARBOARD -> bearing.getClockWise();
            default -> bearing;
        };
    }

    private static Component report(Direction bearing, SightLane.Face face) {
        if (!face.raised()) return text(face.partial() ? "gap" : face.posts() == 0 ? "none" : "idle",
                direction(bearing), face.posts());
        var tap = face.socket() == SightLane.END ? text("end") : direction(branch(bearing, face.socket()));
        var seen = text("stop", direction(bearing), face.blocks(), tap, cause(face).label(),
                face.matches(), face.posts());
        return face.partial() ? text("partial", seen) : seen;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof RouteFlagEntity unit))
            return Component.translatable("status.veilmatics.power_probe.unloaded");
        var carrier = PowerCableBlock.loaded(level, pos.below());
        var right = state.getValue(FACING).getClockWise();
        if (carrier == null || !mount(carrier)) return text("mount");
        if (!carries(carrier, right.getAxis())) return text("turn");
        return text("read", glance(state), report(right.getOpposite(), unit.side(false)),
                report(right, unit.side(true)));
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                          Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!hit.getBlockPos().equals(pos)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer actor) {
            if (!MachinePorts.permitted(actor, server, pos)
                    || !(TransportBlockEntity.present(server, pos) instanceof RouteFlagEntity unit)
                    || unit.getBlockState() != state) return InteractionResult.FAIL;
            var right = state.getValue(FACING).getClockWise();
            var offset = hit.getLocation().subtract(net.minecraft.world.phys.Vec3.atCenterOf(pos));
            double scale = offset.x * right.getStepX() + offset.z * right.getStepZ();
            int side = Math.abs(scale) < .18 ? 0 : scale < 0 ? -1 : 1;
            var next = state;
            if (actor.isSecondaryUseActive()) next = state.setValue(FACING, right);
            else if (side == 0) next = state.cycle(LineSemaphoreBlock.WATCH);
            if (next != state && !server.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE))
                return InteractionResult.FAIL;
            unit.refresh(server, next == state ? side : 0, next != state);
            if (next == state && side != 0 && unit.side(side > 0).raised()) {
                var stop = unit.side(side > 0);
                var mark = report(side > 0 ? right : right.getOpposite(), stop);
                actor.sendOverlayMessage(stop.held() ? text("pin", mark) : mark);
            } else actor.sendOverlayMessage(readStatus(server, pos, unit.getBlockState()));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof RouteFlagEntity unit ? unit.strength() : 0;
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        ComparatorOutput.updateTransport(level, pos, this);
    }
}
