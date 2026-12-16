package io.github.tki_sor.veilmatics.server;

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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Sits on the unused leg of a level T. Only the front contact can energize
/// ordinary rail; the real rail block remains the sole owner of its curve.
public final class PointStandBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LEFT = BooleanProperty.create("left");
    public static final BooleanProperty ALARM = BooleanProperty.create("alarm");
    private static final VoxelShape BODY = box(1, 0, 1, 15, 16, 15);

    public PointStandBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LEFT, false).setValue(ALARM, true));
    }

    static Direction arm(Direction facing, boolean left) {
        return left ? facing.getCounterClockWise() : facing.getClockWise();
    }

    /// Vanilla selects the west or north exit when a flat T is powered.
    @Override protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return arm(state.getValue(FACING), state.getValue(LEFT)).getAxisDirection() == Direction.AxisDirection.NEGATIVE
                ? 15 : 0;
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }

    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return side == state.getValue(FACING).getOpposite() ? ownSignal(state, level, pos) : 0;
    }

    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return getSignal(state, level, pos, side);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LEFT, ALARM);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return mirror == Mirror.NONE ? state : state.setValue(FACING, mirror.mirror(state.getValue(FACING))).cycle(LEFT);
    }

    @Override public PointStandEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PointStandEntity(pos, state);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(level, pos) instanceof PointStandEntity points) points.advance(level);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return TransportBlockEntity.present(level, pos) instanceof PointStandEntity points
                ? points.readout() : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty()) return InteractionResult.PASS;
        boolean sampling = player.isSecondaryUseActive();
        if (!TransportBlock.canUseTransport(level, pos, player, true) || !hit.getBlockPos().equals(pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(TransportBlockEntity.present(server, pos) instanceof PointStandEntity points)
                    || points.getBlockState() != state) return InteractionResult.FAIL;
            player.sendOverlayMessage(points.set(server, sampling, player.getOffhandItem()));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction face) {
        return level.getBlockEntity(pos) instanceof PointStandEntity points ? points.signal() : 0;
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        level.updateNeighborsAt(pos, this);
        ComparatorOutput.updateTransport(level, pos, this);
    }
}
