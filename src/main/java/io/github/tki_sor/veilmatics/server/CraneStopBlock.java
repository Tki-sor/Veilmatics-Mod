package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.HoistChain;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Clips onto the top flange. The beam underneath is still a passive, continuous
/// rail. No polling or global registration: the hoist reads its own short line.
public final class CraneStopBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    public static final BooleanProperty ARRIVAL = BlockStateProperties.TRIGGERED;
    /// False on every pre-existing sign. A collection plate opens a new
    /// source, never a destination, even when the card has no sample.
    public static final BooleanProperty SOURCE = BooleanProperty.create("collect");
    public static final IntegerProperty DROP = IntegerProperty.create("drop", HoistChain.SHALLOW, HoistChain.DEEP);
    private static final String PREFIX = "status.veilmatics.crane_stop.";
    private static final VoxelShape X = box(1, 0, 2, 15, 9, 14);
    private static final VoxelShape Z = box(2, 0, 1, 14, 9, 15);

    public CraneStopBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.Z).setValue(ARRIVAL, false)
                .setValue(SOURCE, false).setValue(DROP, HoistChain.SHALLOW));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, ARRIVAL, SOURCE, DROP);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(AXIS) == Direction.Axis.X ? X : Z;
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        var rail = PowerCableBlock.loaded(context.getLevel(), context.getClickedPos().below());
        return rail != null && rail.getBlock() instanceof CraneRailBlock
                ? defaultBlockState().setValue(AXIS, rail.getValue(CraneRailBlock.AXIS)) : null;
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).getBlock() instanceof CraneRailBlock;
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        if (side != Direction.DOWN) return state;
        return neighbor.getBlock() instanceof CraneRailBlock
                ? state.setValue(AXIS, neighbor.getValue(CraneRailBlock.AXIS)) : Blocks.AIR.defaultBlockState();
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotate) {
        return state.setValue(AXIS, rotate.rotate(state.getValue(AXIS) == Direction.Axis.X
                ? Direction.EAST : Direction.SOUTH).getAxis());
    }

    @Override public CraneStopEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CraneStopEntity(pos, state);
    }

    public static int depth(BlockState state) {
        return state.getBlock() instanceof CraneStopBlock ? state.getValue(DROP) : HoistChain.SHALLOW;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var order = order(level, pos, state);
        return depth(state) == HoistChain.SHALLOW ? order : Component.translatable(PREFIX + "long", depth(state), order);
    }

    private Component order(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof CraneStopEntity stop))
            return Component.translatable("status.veilmatics.power_probe.unloaded");
        var sample = stop.item();
        if (sample == Items.AIR) return Component.translatable("status.veilmatics.crane.unknown");
        boolean wait = level.isAreaLoaded(pos, 1) && level.hasNeighborSignal(pos);
        if (state.getValue(SOURCE)) {
            if (sample == null) return Component.translatable(PREFIX + (wait ? "dispatch_hold" : "dispatch"));
            return Component.translatable(PREFIX + (wait ? "collect_hold" : "collect"),
                    sample.getDefaultInstance().getHoverName(), stop.goal());
        }
        if (sample == null) return Component.translatable(PREFIX + "empty");
        return Component.translatable(PREFIX + (wait ? "hold" : "demand"),
                sample.getDefaultInstance().getHoverName(), stop.goal());
    }

    InteractionResult reverse(Level level, BlockPos pos, Player player, BlockState state) {
        if (!TransportBlock.canUseTransport(level, pos, player, true)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(TransportBlockEntity.present(server, pos) instanceof CraneStopEntity stop)
                    || stop.getBlockState() != state) return InteractionResult.FAIL;
            var flipped = state.cycle(SOURCE);
            if (!server.setBlock(pos, flipped, Block.UPDATE_CLIENTS)) return InteractionResult.FAIL;
            player.sendOverlayMessage(readStatus(server, pos, flipped));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                      Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        // An iron chain is the gauge, not a new slot or recipe. Old plates
        // and bare end buffers keep their original two-cell drop.
        if (stack.is(Items.IRON_CHAIN) && !player.isSecondaryUseActive()) {
            if (!TransportBlock.canUseTransport(level, pos, player, true) || !hit.getBlockPos().equals(pos))
                return InteractionResult.FAIL;
            if (level instanceof ServerLevel server) {
                if (!(TransportBlockEntity.present(server, pos) instanceof CraneStopEntity stop)
                        || stop.getBlockState() != state) return InteractionResult.FAIL;
                var next = state.cycle(DROP);
                if (!server.setBlock(pos, next, Block.UPDATE_CLIENTS)) return InteractionResult.FAIL;
                player.sendOverlayMessage(Component.translatable(PREFIX + "adjust", depth(next), depth(next) - 1));
            }
            return InteractionResult.SUCCESS;
        }
        if (!stack.isEmpty()) return InteractionResult.PASS;
        boolean write = player.isSecondaryUseActive();
        if (!TransportBlock.canUseTransport(level, pos, player, write) || !hit.getBlockPos().equals(pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(TransportBlockEntity.present(server, pos) instanceof CraneStopEntity stop)
                    || stop.getBlockState() != state) return InteractionResult.FAIL;
            var sample = CraneManifest.sample(player.getOffhandItem());
            if (sample == null && write) {
                player.sendOverlayMessage(Component.translatable("status.veilmatics.crane.plain"));
            } else {
                if (write && sample != null) stop.configure(server, sample);
                player.sendOverlayMessage(readStatus(server, pos, state));
            }
        }
        return InteractionResult.SUCCESS;
    }

    /// A ten-tick punch on a real handoff: receipt or dispatch.
    static void received(ServerLevel level, CraneStopEntity stop) {
        var pos = stop.getBlockPos();
        if (stop.isRemoved() || TransportBlockEntity.present(level, pos) != stop
                || !ComparatorOutput.canNotify(level, pos)) return;
        var state = stop.getBlockState();
        if (!level.setBlock(pos, state.setValue(ARRIVAL, true), Block.UPDATE_CLIENTS)) return;
        level.scheduleTick(pos, state.getBlock(), OverheadTravel.PERIOD);
        ComparatorOutput.updateTransport(level, pos, state.getBlock());
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.getValue(ARRIVAL)) return;
        if (!ComparatorOutput.canNotify(level, pos)) {
            level.scheduleTick(pos, this, OverheadTravel.PERIOD);
            return;
        }
        level.setBlock(pos, state.setValue(ARRIVAL, false), Block.UPDATE_CLIENTS);
        ComparatorOutput.updateTransport(level, pos, this);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return state.getValue(ARRIVAL) ? 15 : 0;
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(ARRIVAL)) ComparatorOutput.updateTransport(level, pos, this);
    }
}
