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
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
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

/// The first post selected is the powered end. Both ends have identical
/// load / landing directions so a mirrored line is easy to read.
public final class RopewayStationBlock extends BaseEntityBlock implements PowerInlet, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape BODY = box(0, 0, 0, 16, 16, 16);

    public RopewayStationBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(RopeMastBlock.CROWN, true));
    }

    @Override public boolean acceptsPower(BlockState state, Direction face) {
        return face == Direction.UP || face.getAxis() == state.getValue(FACING).getClockWise().getAxis();
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, RopeMastBlock.CROWN);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                               BlockPos pos, Direction side, BlockPos at, BlockState other, RandomSource random) {
        return side == Direction.UP ? state.setValue(RopeMastBlock.CROWN, !(other.getBlock() instanceof RopeMastBlock)) : state;
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override public RopewayStationEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RopewayStationEntity(pos, state);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(level, pos) instanceof RopewayStationEntity dock) dock.advance(level);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return TransportBlockEntity.present(level, pos) instanceof RopewayStationEntity dock
                ? dock.readout() : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty() || !player.getMainHandItem().isEmpty())
            return InteractionResult.PASS;
        boolean setting = player.isSecondaryUseActive();
        if (!TransportBlock.canUseTransport(level, pos, player, setting) || !hit.getBlockPos().equals(pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(TransportBlockEntity.present(server, pos) instanceof RopewayStationEntity dock)
                    || dock.getBlockState() != state) return InteractionResult.FAIL;
            player.sendOverlayMessage(dock.atBay(server, player, setting));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction face) {
        return level.getBlockEntity(pos) instanceof RopewayStationEntity dock ? dock.signal() : 0;
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        ComparatorOutput.updateTransport(level, pos, this);
    }
}
