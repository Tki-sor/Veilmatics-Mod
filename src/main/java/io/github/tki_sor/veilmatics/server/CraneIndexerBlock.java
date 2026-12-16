package io.github.tki_sor.veilmatics.server;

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
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A twelve-stop escapement on top of the drive. No reservations, polling,
/// placeable inventory or second copy of a consignment. A delivery moves
/// the index; approaching a sign, a jam or an aborted pickup does not.
public final class CraneIndexerBlock extends Block implements PowerProbeItem.LocalReadout {
    private static final String PREFIX = "status.veilmatics.crane_indexer.";
    public static final IntegerProperty POLICY = IntegerProperty.create("policy", 0, 2);
    public static final IntegerProperty BERTH = IntegerProperty.create("berth", 0, OverheadTravel.MAX_SPAN);
    public static final BooleanProperty TRIP = BlockStateProperties.TRIGGERED;
    private static final VoxelShape BODY = box(1, 0, 1, 15, 9, 15);

    public CraneIndexerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(POLICY, 0).setValue(BERTH, 0).setValue(TRIP, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(POLICY, BERTH, TRIP);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY;
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        var below = PowerCableBlock.loaded(context.getLevel(), context.getClickedPos().below());
        return below != null && below.getBlock() instanceof BridgeCraneBlock ? defaultBlockState() : null;
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).getBlock() instanceof BridgeCraneBlock;
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        return side == Direction.DOWN && !(neighbor.getBlock() instanceof BridgeCraneBlock)
                ? Blocks.AIR.defaultBlockState() : state;
    }

    /// Return the first stop after the last successful delivery. A negative
    /// value scans from the far end inwards; zero is the traditional order.
    static int order(BlockState state, int span) {
        if (!(state.getBlock() instanceof CraneIndexerBlock)) return 0;
        return switch (state.getValue(POLICY)) {
            case 1 -> -1;
            case 2 -> 0;
            default -> Math.min(state.getValue(BERTH), span) % span;
        };
    }

    /// Columns are 1-based. The final unmarked hopper is checked separately,
    /// after every named order has claimed its material even when held.
    static int column(int order, int span, int step) {
        if (step > span) return span;
        if (order == 0) return step;
        return order < 0 ? span + 1 - step : (step - 1 + order) % span + 1;
    }

    static void received(ServerLevel level, BridgeCraneEntity owner, int berth) {
        var pos = owner.getBlockPos().above();
        if (owner.isRemoved() || level.getBlockEntity(owner.getBlockPos()) != owner
                || !level.isInWorldBounds(pos)) return;
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof CraneIndexerBlock)) return;
        var next = state.setValue(BERTH, berth).setValue(TRIP, true);
        if (!level.setBlock(pos, next, Block.UPDATE_CLIENTS)) return;
        level.scheduleTick(pos, next.getBlock(), OverheadTravel.PERIOD);
        ComparatorOutput.updateTransport(level, pos, next.getBlock());
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(TRIP)) level.setBlock(pos, state.setValue(TRIP, false), Block.UPDATE_CLIENTS);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var title = Component.translatable(PREFIX + state.getValue(POLICY));
        int slot = state.getValue(BERTH);
        return slot == 0 ? Component.translatable(PREFIX + "new", title)
                : Component.translatable(PREFIX + "last", title, slot);
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty()) return InteractionResult.PASS;
        if (!TransportBlock.canUseTransport(level, pos, player, true) || !hit.getBlockPos().equals(pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (level.getBlockState(pos) != state) return InteractionResult.FAIL;
            var next = player.isSecondaryUseActive()
                    ? state.setValue(BERTH, 0).setValue(TRIP, false) : state.cycle(POLICY);
            if (state != next && !level.setBlock(pos, next, Block.UPDATE_CLIENTS)) return InteractionResult.FAIL;
            if (!next.getValue(BERTH).equals(state.getValue(BERTH))) ComparatorOutput.updateTransport(server, pos, this);
            player.sendOverlayMessage(readStatus(server, pos, next));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return state.getValue(BERTH);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(BERTH) > 0) ComparatorOutput.updateTransport(level, pos, this);
    }
}
