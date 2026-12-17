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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class FreightGateBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape DECK = Block.box(0, 0, 0, 16, 9, 16);

    public FreightGateBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return DECK;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return aim(context.getLevel(), context.getClickedPos(), defaultBlockState(), context.getHorizontalDirection());
    }

    public static BlockState aim(Level level, BlockPos pos, BlockState shell, Direction manual) {
        Direction single = null;
        for (var toward : Direction.Plane.HORIZONTAL) {
            var state = PowerCableBlock.loaded(level, pos.relative(toward));
            if (state == null || !(state.getBlock() instanceof TransportBlock.Belt
                    && ConveyorGeometry.admits(state, toward, false, false)
                    || WorksCrateBlock.dock(state) || state.getBlock() instanceof PalletRackBlock
                    || state.getBlock() instanceof WeighPanBlock)) continue;
            if (single != null) return shell.setValue(FACING, manual);
            single = toward;
        }
        return shell.setValue(FACING, single == null ? manual : single);
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override public FreightGateEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FreightGateEntity(pos, state);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof FreightGateEntity gate) gate.step(level);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof FreightGateEntity gate ? gate.readout(level)
                : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        boolean rotate = player.isSecondaryUseActive();
        if (hand != InteractionHand.MAIN_HAND || stack.getItem() instanceof PowerProbeItem
                || !stack.isEmpty() && (rotate || hit.getDirection() != Direction.UP || CraneManifest.article(stack) == null))
            return InteractionResult.PASS;
        if (!TransportBlock.canUseTransport(level, pos, player, true) || !hit.getBlockPos().equals(pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(level.getBlockEntity(pos) instanceof FreightGateEntity gate) || gate.getBlockState() != state
                    || !ItemStack.matches(stack, player.getMainHandItem())) return InteractionResult.FAIL;
            if (rotate) {
                if (!level.setBlock(pos, state.setValue(FACING, state.getValue(FACING).getClockWise()), Block.UPDATE_ALL))
                    return InteractionResult.FAIL;
            } else gate.adjust(server, player, stack);
            player.sendOverlayMessage(readStatus(server, pos, level.getBlockState(pos)));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof FreightGateEntity gate ? gate.signal() : 0;
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState before, boolean moved) {
        if (state != before) FreightHubEntity.changed(level, pos);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        FreightHubEntity.changed(level, pos);
        ComparatorOutput.updateTransport(level, pos, this);
    }
}
