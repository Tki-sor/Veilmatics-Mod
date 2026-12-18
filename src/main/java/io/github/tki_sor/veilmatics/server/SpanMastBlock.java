package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import io.github.tki_sor.veilmatics.simulation.SpanLoss;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A single straight, unspliced overhead crossing. Its local copper tap
/// points away from the span or down the pole. The far network is asked to
/// pay only when the receiving workshop actually requests a delivery.
public sealed class SpanMastBlock extends BaseEntityBlock implements PowerInlet, PowerProbeItem.LocalReadout
        permits WindingBlock {
    private static final String STATUS = "status.veilmatics.span_mast.";
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty RECEIVE = BooleanProperty.create("receive");
    public static final BooleanProperty DOWN = BooleanProperty.create("foot");
    public static final IntegerProperty LOAD = IntegerProperty.create("load", 0, 4);
    private static final java.util.Map<Direction, VoxelShape> FOOT = Shapes.rotateHorizontal(Shapes.or(
            box(1, 0, 2, 15, 3, 14), box(2, 3, 2, 14, 9, 13),
            box(1, 9, 6, 15, 11, 13),
            box(2, 11, 7, 6, 15, 13), box(10, 11, 7, 14, 15, 13)));
    private static final java.util.Map<Direction, VoxelShape> TAP = Shapes.rotateHorizontal(Shapes.or(
            FOOT.get(Direction.NORTH), box(5, 5, 0, 11, 10, 2)));

    public SpanMastBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(RECEIVE, false)
                .setValue(DOWN, false).setValue(LOAD, 0));
    }

    @Override public MastHead newBlockEntity(BlockPos pos, BlockState state) {
        return new MastHead(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (state.getValue(DOWN) ? FOOT : TAP).get(state.getValue(FACING));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, RECEIVE, DOWN, LOAD);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return orient(context.getLevel(), context.getClickedPos(), context.getHorizontalDirection().getOpposite(),
                context.isSecondaryUseActive());
    }

    /// The command camera and normal placement share the same mate search.
    public BlockState orient(Level level, BlockPos pos, Direction facing, boolean manual) {
        var below = PowerCableBlock.loaded(level, pos.below());
        var open = defaultBlockState().setValue(FACING, facing)
                .setValue(DOWN, below != null && below.getBlock() instanceof PowerCableBlock);
        if (manual) return open;
        if (placement(level, pos, open).aligned()) return match(level, pos, open);
        BlockState candidate = null;
        for (var side : Direction.Plane.HORIZONTAL) {
            if (side == facing) continue;
            var trial = open.setValue(FACING, side);
            if (!placement(level, pos, trial).aligned()) continue;
            if (candidate != null) return open;
            candidate = trial;
        }
        return candidate == null ? open : match(level, pos, candidate);
    }

    private static BlockState match(Level level, BlockPos pos, BlockState state) {
        var run = placement(level, pos, state);
        return state.setValue(RECEIVE, run.cause == Cause.SAME);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    public static Direction tap(BlockState state) {
        if (!state.getValue(DOWN)) return state.getValue(FACING);
        return state.getBlock() instanceof WindingBlock ? Direction.UP : Direction.DOWN;
    }

    @Override public boolean acceptsPower(BlockState state, Direction face) {
        return !state.getValue(RECEIVE) && face == tap(state);
    }

    public static boolean supplies(BlockState state) {
        return state.getBlock() instanceof SpanMastBlock && state.getValue(RECEIVE);
    }

    public enum Cause { CLEAR, EMPTY, BLOCKED, FACING, SAME, CLOSE, UNLOADED, NO_MATE, OBSTRUCTED, BASE }

    public enum Bus { PLAIN, SEPARATE, PARALLEL }

    public record Run(Cause cause, int length, Bus bus) {
        public Run(Cause cause, int length) { this(cause, length, Bus.PLAIN); }

        public boolean aligned() { return cause == Cause.CLEAR || cause == Cause.SAME; }
        public boolean linked() { return cause == Cause.CLEAR; }
        public boolean elevated() { return bus != Bus.PLAIN; }
    }

    /// Setting down the second bare mast may already use the far winding to
    /// aim across a long reach. Until the second winding is fitted neither
    /// the renderer nor the electrical graph will connect such a span.
    private static Run placement(Level level, BlockPos pos, BlockState state) {
        return inspect(level, pos, state, false, true);
    }

    public static Run survey(Level level, BlockPos pos, BlockState state, boolean active) {
        return inspect(level, pos, state, active, false);
    }

    private static Run inspect(Level level, BlockPos pos, BlockState state, boolean active, boolean fitting) {
        boolean upper = state.getBlock() instanceof WindingBlock;
        var base = upper ? pos.below() : pos;
        var crown = upper ? state : PowerCableBlock.loaded(level, pos.above());
        var lower = upper ? PowerCableBlock.loaded(level, base) : state;
        boolean paired = WindingBlock.fitted(lower, crown);
        if (upper && !paired) return new Run(Cause.BASE, 0);
        var beam = state.getValue(FACING).getOpposite();
        var cursor = base.mutable();
        int chunkX = Integer.MIN_VALUE, chunkZ = Integer.MIN_VALUE;
        net.minecraft.world.level.chunk.LevelChunk chunk = null;
        int end = paired || fitting ? SpanLoss.BOOST_MAX : SpanLoss.MAX;
        int obstruction = 0;
        for (int d = 1; d <= end; d++) {
            cursor.move(beam);
            int x = cursor.getX() >> 4, z = cursor.getZ() >> 4;
            if (x != chunkX || z != chunkZ) {
                chunkX = x;
                chunkZ = z;
                chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null || active && level instanceof ServerLevel server
                        && !PowerCableBlock.activePosition(server, cursor)) return new Run(Cause.UNLOADED, d);
            }
            var target = chunk.getBlockState(cursor);
            if (target.isAir()) {
                if ((paired || fitting) && obstruction == 0) {
                    cursor.move(Direction.UP);
                    if (!chunk.getBlockState(cursor).isAir()) obstruction = d;
                    cursor.move(Direction.DOWN);
                    if (obstruction > 0) {
                        if (upper || d > SpanLoss.MAX) return new Run(Cause.OBSTRUCTED, obstruction);
                        end = SpanLoss.MAX;
                    }
                }
                continue;
            }
            if (!WindingBlock.base(target)) return new Run(Cause.BLOCKED, d);
            if (d < SpanLoss.MIN) return new Run(Cause.CLOSE, d);
            if (target.getValue(FACING) != beam) return new Run(Cause.FACING, d);
            Cause result = target.getValue(RECEIVE) == state.getValue(RECEIVE) ? Cause.SAME : Cause.CLEAR;
            if (obstruction == 0 && (paired || fitting)) {
                cursor.move(Direction.UP);
                var top = chunk.getBlockState(cursor);
                if (WindingBlock.fitted(target, top)) {
                    if (!paired) return new Run(result, d);
                    boolean assist = crown.getValue(WindingBlock.LINK) && top.getValue(WindingBlock.LINK);
                    return new Run(result, d, assist ? Bus.PARALLEL : Bus.SEPARATE);
                }
            }
            if (upper || d > SpanLoss.MAX) return new Run(Cause.NO_MATE, d);
            return new Run(result, d);
        }
        return new Run(Cause.EMPTY, end);
    }

    private static boolean available(ServerLevel level, BlockPos pos) {
        return PowerCableBlock.activePosition(level, pos) && level.isAreaLoaded(pos, PowerDisconnectBlock.SIGNAL_RADIUS)
                && !level.hasNeighborSignal(pos);
    }

    /// Check the real span and its sending feed without using any capacity
    /// quota or metering energy. The sender scan itself disallows another span.
    static boolean connectedFeed(ServerLevel level,BlockPos pos,BlockState state,Direction output){
        if(!supplies(state)||output!=tap(state)||!available(level,pos)
                ||!(TransportBlockEntity.present(level,pos) instanceof MastHead))return false;
        var run=survey(level,pos,state,true);
        if(!run.linked())return false;
        var send=pos.relative(state.getValue(FACING).getOpposite(),run.length);
        if(connectedSender(level,send))return true;
        return run.bus==Bus.PARALLEL&&connectedSender(level,state.getBlock() instanceof WindingBlock?send.below():send.above());
    }

    private static boolean connectedSender(ServerLevel level,BlockPos at){
        var state=PowerCableBlock.loaded(level,at);
        return state!=null&&state.getBlock() instanceof SpanMastBlock&&!supplies(state)&&available(level,at)
            &&TransportBlockEntity.present(level,at) instanceof MastHead&&PowerCableBlock.connectedSupply(level,at,null);
    }

    /// No relay chaining: each source search stops at the first upstream
    /// overhead head. A parallel bank tries its own tap before the other; the
    /// donor uses its own copper quota and the same protected inventory.
    static int deliver(ServerLevel level, BlockPos pos, BlockState state, Direction output, int wanted,
                       boolean commit, BlockPos owner, @Nullable SlotChange reserved) {
        if (wanted <= 0 || !supplies(state) || output != tap(state) || !available(level, pos)) return 0;
        var run = survey(level, pos, state, true);
        if (!run.linked() || !(TransportBlockEntity.present(level, pos) instanceof MastHead drop)) return 0;
        var send = pos.relative(state.getValue(FACING).getOpposite(), run.length);
        int out = pull(level, send, run, wanted, commit, owner, reserved);
        if (run.bus == Bus.PARALLEL && out < wanted) {
            var other = state.getBlock() instanceof WindingBlock ? send.below() : send.above();
            // Re-fetch the contact: a generator may have toggled a relay.
            if (PowerCableBlock.loaded(level, pos) == state && available(level, pos))
                out += pull(level, other, run, wanted - out, commit, owner, reserved);
        }
        if (commit && out > 0 && !drop.isRemoved()) drop.paid(level, out);
        return out;
    }

    private static int pull(ServerLevel level, BlockPos send, Run run, int wanted,
                            boolean commit, BlockPos owner, @Nullable SlotChange reserved) {
        if (!available(level, send)
                || !(TransportBlockEntity.present(level, send) instanceof MastHead feed) || !feed.enter()) return 0;
        try {
            boolean raised = run.elevated();
            int debt = feed.debt(raised);
            int bid = SpanLoss.request(wanted, run.length, debt, raised);
            int paid = PowerCableBlock.crossing(level, send, bid, commit, owner, reserved);
            if (paid <= 0) return 0;
            if (commit) {
                feed.owe(raised, SpanLoss.remainder(paid, run.length, debt, raised));
                feed.paid(level, paid);
            }
            return SpanLoss.output(paid, run.length, debt, raised);
        } finally {
            feed.leave();
        }
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return Math.min(15, state.getValue(LOAD) * 4);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(LOAD) != 0) ComparatorOutput.update(level, pos, this);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(TransportBlockEntity.present(level, pos) instanceof MastHead head)) return;
        int lamp = SpanLoss.band(head.watts(level.getGameTime()));
        if (state.getValue(LOAD) != lamp && level.setBlock(pos, state.setValue(LOAD, lamp),
                UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) ComparatorOutput.update(level, pos, this);
        if (lamp != 0) level.scheduleTick(pos, this, 1);
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var mode = Component.translatable(STATUS + (state.getValue(RECEIVE) ? "receive" : "send"));
        var run = survey(level, pos, state, true);
        if (!run.linked()) return Component.translatable(STATUS + run.cause.name().toLowerCase(java.util.Locale.ROOT),
                mode, run.length);
        var mate = pos.relative(state.getValue(FACING).getOpposite(), run.length);
        if (!available(level, pos) || !available(level, mate) && (run.bus != Bus.PARALLEL
                || !available(level, state.getBlock() instanceof WindingBlock ? mate.below() : mate.above())))
            return Component.translatable(STATUS + "hold", mode);
        if (run.elevated()) return WindingBlock.performance(level, pos, state, mate, run);
        boolean drop = state.getValue(RECEIVE);
        int input = PowerCircuit.actualW(level, drop ? mate : pos);
        int output = PowerCircuit.actualW(level, drop ? pos : mate);
        return Component.translatable(STATUS + "run", mode, run.length, EngineeringUnits.power(input),
                EngineeringUnits.power(output), EngineeringUnits.power(SpanLoss.ceilingW(run.length)));
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty() && player.isSecondaryUseActive())
            return InteractionResult.PASS;
        if (player.level() != level || !player.mayBuild() || player.isSpectator()
                || !player.isWithinBlockInteractionRange(pos, 0.0) || !level.mayInteract(player, pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!PowerCableBlock.activePosition(server, pos) || PowerCableBlock.loaded(server, pos) != state)
                return InteractionResult.FAIL;
            var next = player.isSecondaryUseActive() ? state.cycle(DOWN)
                    : this instanceof WindingBlock ? state.cycle(WindingBlock.LINK) : state.cycle(RECEIVE);
            if (!server.setBlockAndUpdate(pos, next)) return InteractionResult.FAIL;
            var current = server.getBlockState(pos);
            if (current.is(this) && this instanceof WindingBlock) {
                var key = player.isSecondaryUseActive() ? current.getValue(DOWN) ? "top" : "front"
                        : current.getValue(WindingBlock.LINK) ? "armed" : "isolated";
                player.sendOverlayMessage(Component.translatable("status.veilmatics.line_winding." + key));
            } else if (current.is(this)) player.sendOverlayMessage(player.isSecondaryUseActive()
                    ? Component.translatable(STATUS + (current.getValue(DOWN) ? "foot" : "front"))
                    : readStatus(server, pos, current));
        }
        return InteractionResult.SUCCESS;
    }
}
