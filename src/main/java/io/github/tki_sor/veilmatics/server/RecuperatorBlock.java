package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.HeatBridgeBlock.*;
import static io.github.tki_sor.veilmatics.simulation.CondensingJacket.HEAT_PER_BATCH_J;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A one-block phase-change bank. Each hot plate came from exactly one
/// 16 kJ charge in a real water jacket. It does not cool empty space,
/// consume the coolant or turn low-grade steam heat into reduction heat.
public final class RecuperatorBlock extends Block implements PowerProbeItem.LocalReadout {
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateAll(Shapes.or(
            box(1, 0, 1, 15, 4, 15), box(2, 4, 2, 14, 14, 14), box(4, 5, 0, 12, 12, 16)));
    private static final String KEY = "status.veilmatics.recuperator.";
    private static final int AT_REST = 0, IN = 1, OUT = 2, LOCK = 3;
    public static final IntegerProperty SHUTTLE = IntegerProperty.create("shuttle", AT_REST, LOCK);
    private static final int UPDATE = UPDATE_KNOWN_SHAPE | UPDATE_CLIENTS;
    private static final int ADVANCE = io.github.tki_sor.veilmatics.simulation.CondensingJacket.REARM_TICKS;

    public RecuperatorBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(HEAT, 0).setValue(SHUTTLE, AT_REST));
    }
    public static int light(BlockState state) { return state.getValue(HEAT) * 2; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HEAT, SHUTTLE);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction side = context.getClickedFace();
        BlockState base = context.getLevel().getBlockState(context.getClickedPos().relative(side.getOpposite()));
        Direction toward = context.getHorizontalDirection().getOpposite();
        if (side.getAxis().isHorizontal()) {
            if (base.getBlock() instanceof SurgeTankBlock) toward = side;
            else if (receiver(base, side)) toward = side.getOpposite();
        }
        return defaultBlockState().setValue(FACING, toward);
    }
    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState state, Mirror turn) {
        return state.setValue(FACING, turn.mirror(state.getValue(FACING)));
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return state.getValue(HEAT);
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(HEAT) != 0 && ComparatorOutput.canNotify(level, pos)) ComparatorOutput.update(level, pos, this);
    }

    public static boolean receiver(@Nullable BlockState target, Direction flow) {
        if (target == null || !flow.getAxis().isHorizontal()) return false;
        if (target.getBlock() instanceof CharcoalKilnBlock) return true;
        return (target.is(ContentRegistry.ALLOY_FURNACE.get()) || target.is(ContentRegistry.MECHANICAL_PRESS.get()))
                && target.getValue(FACING).getAxis() != flow.getAxis();
    }
    private static boolean open(ServerLevel level, BlockPos pos) {
        return PowerCableBlock.activePosition(level, pos) && level.isAreaLoaded(pos, 1)
                && !level.hasNeighborSignal(pos);
    }

    /// The press/furnace calls this only during a request for low-grade preheat.
    /// The back may be disconnected: energy already transferred remains available.
    static boolean ready(ServerLevel level, BlockPos pos, BlockState state, Direction flow) {
        return state.getValue(HEAT) == CAPACITY && state.getValue(FACING) == flow && open(level, pos)
                && receiver(PowerCableBlock.loaded(level, pos.relative(flow)), flow);
    }
    static BlockState discharged(BlockState state) {
        return state.setValue(HEAT, 0).setValue(SHUTTLE, OUT);
    }
    static void wake(ServerLevel level, BlockPos pos, BlockState state) {
        if (!level.getBlockTicks().hasScheduledTick(pos, state.getBlock()))
            level.scheduleTick(pos, state.getBlock(), ADVANCE);
    }

    private static boolean docked(@Nullable BlockState state, Direction face) {
        return state != null && state.getBlock() instanceof RecuperatorBlock && state.getValue(FACING) == face;
    }

    /// The menu distinguishes installed capacity, occupied plates and additional
    /// usable positions; redstone holds both directions without destroying heat.
    static int reserve(ServerLevel level, BlockPos site) {
        int count = 0, stored = 0, free = 0;
        for (Direction face : Direction.Plane.HORIZONTAL) {
            var pos = site.relative(face);
            var state = PowerCableBlock.loaded(level, pos);
            if (!docked(state, face)) continue;
            count++;
            stored += state.getValue(HEAT);
            if (open(level, pos)) free += CAPACITY - state.getValue(HEAT);
        }
        return count | stored << 3 | free << 8;
    }

    /// Share a single charge among the available units by picking a least
    /// filled one. A jacket draw is never multiplied by the number of outlets.
    static boolean pickUp(ServerLevel level, BlockPos tank) {
        Direction best = null;
        int low = CAPACITY;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var pos = tank.relative(side);
            var state = PowerCableBlock.loaded(level, pos);
            if (!docked(state, side) || state.getValue(HEAT) >= low || !open(level, pos)) continue;
            best = side;
            low = state.getValue(HEAT);
            if (low == 0) break;
        }
        if (best == null) return false;
        var pos = tank.relative(best);
        var state = PowerCableBlock.loaded(level, pos);
        if (!docked(state, best) || state.getValue(HEAT) != low) return false;
        var loaded = state.setValue(HEAT, low + 1).setValue(SHUTTLE, IN);
        // No neighbor or comparator callbacks mid-transaction. Delivery to
        // the receiver already sends its own comparator update on commit.
        if (!level.setBlock(pos, loaded, UPDATE)) return false;
        wake(level, pos, loaded);
        return true;
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved) {
        if (level instanceof ServerLevel server && !docked(previous, state.getValue(FACING))) wake(server, pos, state);
    }
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block source,
                                             @Nullable Orientation from, boolean moved) {
        if (level instanceof ServerLevel server) wake(server, pos, state);
    }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int previous = state.getValue(SHUTTLE);
        boolean closed = !open(level, pos);
        int next = closed ? LOCK : AT_REST;
        var parked = state.setValue(SHUTTLE, next);
        if (previous != next && !level.setBlock(pos, parked, UPDATE)) return;
        if (previous == IN && ComparatorOutput.canNotify(level, pos)) ComparatorOutput.update(level, pos, this);
        if (closed || parked.getValue(HEAT) == CAPACITY || PowerCableBlock.loaded(level, pos) != parked) return;
        // A fifth batch may still be sitting in the tank after all four
        // plates filled. Re-arm on actual discharge, placement or unlock.
        ProcessBuffer.scavenge(level, pos.relative(parked.getValue(FACING).getOpposite()));
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server)
            actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        Direction flow = state.getValue(FACING);
        var source = PowerCableBlock.loaded(level, pos.relative(flow.getOpposite()));
        var target = PowerCableBlock.loaded(level, pos.relative(flow));
        int plates = state.getValue(HEAT);
        String phase;
        if (!open(level, pos)) phase = "held";
        else if (plates == CAPACITY && target != null && target.getBlock() instanceof CharcoalKilnBlock) phase = "kiln";
        else if (plates == CAPACITY) phase = receiver(target, flow) ? "ready" : "full";
        else if (source == null || !(source.getBlock() instanceof SurgeTankBlock)) phase = "missing";
        else phase = receiver(target, flow) ? "charging" : "collect";
        return Component.translatable(KEY + "status", plates, EngineeringUnits.energy(plates * HEAT_PER_BATCH_J),
                Component.translatable(KEY + phase));
    }
}
