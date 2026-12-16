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

/// Pair of low roller tables directly below two adjacent cable terminals.
/// Each table faces the other. Only a shift-click changes the mechanism:
/// lift the contents out by hand, or turn an empty bed to aim its rails.
public final class RopeTurnBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    public RopeTurnBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Block.box(0, 0, 0, 16, 16, 16);
    }

    /// A second unit can be fitted without climbing around an active station.
    /// Never choose between two possible mates on the player's behalf.
    public static BlockState aim(Level level, BlockPos pos, BlockState table, Direction manual) {
        Direction found = null;
        for (var toward : Direction.Plane.HORIZONTAL) {
            var state = PowerCableBlock.loaded(level, pos.relative(toward));
            if (state != null && state.getBlock() instanceof RopeTurnBlock
                    && state.getValue(FACING) == toward.getOpposite()) {
                if (found != null) return table.setValue(FACING, manual);
                found = toward;
            }
        }
        return table.setValue(FACING, found == null ? manual : found);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return aim(context.getLevel(), context.getClickedPos(), defaultBlockState(), context.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override public RopeTurnEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RopeTurnEntity(pos, state);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var table = RopeTurnEntity.at(level, pos);
        if (table != null) table.arrival(level);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var table = RopeTurnEntity.at(level, pos);
        return table == null ? Component.translatable("status.veilmatics.power_probe.unloaded") : table.readout(level);
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty()) return InteractionResult.PASS;
        boolean setting = player.isSecondaryUseActive();
        if (!TransportBlock.canUseTransport(level, pos, player, setting) || !hit.getBlockPos().equals(pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            var table = RopeTurnEntity.at(server, pos);
            if (table == null || table.getBlockState() != state || !player.getMainHandItem().isEmpty())
                return InteractionResult.FAIL;
            if (setting && table.empty()) {
                var next = state.setValue(FACING, state.getValue(FACING).getClockWise());
                if (!level.setBlock(pos, next, Block.UPDATE_ALL)) return InteractionResult.FAIL;
            } else if (setting) table.takeBack(server, player);
            player.sendOverlayMessage(readStatus(server, pos, level.getBlockState(pos)));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof RopeTurnEntity table ? table.signal(level.getGameTime()) : 0;
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        ComparatorOutput.updateTransport(level, pos, this);
    }
}
