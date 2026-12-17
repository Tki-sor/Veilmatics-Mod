package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class FreightDispatcherBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty LOT = RopeLoaderBlock.LOT;
    private static final VoxelShape DECK = Block.box(0, 0, 0, 16, 13, 16);

    public FreightDispatcherBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LOT, 2));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LOT);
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
            if (state == null || !(state.getBlock() instanceof RopewayStationBlock)
                    || state.getValue(RopewayStationBlock.FACING) != toward) continue;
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

    @Override public FreightDispatcherEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FreightDispatcherEntity(pos, state);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof FreightDispatcherEntity table ? table.readout(level)
                : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty()) return InteractionResult.PASS;
        if (!TransportBlock.canUseTransport(level, pos, player, true) || !hit.getBlockPos().equals(pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(level.getBlockEntity(pos) instanceof FreightDispatcherEntity table) || table.getBlockState() != state
                    || !player.getMainHandItem().isEmpty()) return InteractionResult.FAIL;
            var next = player.isSecondaryUseActive()
                    ? state.setValue(FACING, state.getValue(FACING).getClockWise()) : state.cycle(LOT);
            if (!level.setBlock(pos, next, Block.UPDATE_ALL)) return InteractionResult.FAIL;
            if (TransportBlockEntity.present(server, pos) == table) {
                table.revise(server);
                player.sendOverlayMessage(table.readout(server));
            }
        }
        return InteractionResult.SUCCESS;
    }
}
