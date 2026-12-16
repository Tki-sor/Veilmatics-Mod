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

/// The hoist owns the only travelling inventory on this runway. Power may
/// enter from either side, the top or behind, but not through the moving car.
public final class BridgeCraneBlock extends BaseEntityBlock implements PowerInlet, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape BODY = box(0, 4, 0, 16, 16, 16);

    public BridgeCraneBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override public boolean acceptsPower(BlockState state, Direction face) {
        return face != Direction.DOWN && face != state.getValue(FACING);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var towards = context.getClickedFace().getOpposite();
        var backing = PowerCableBlock.loaded(context.getLevel(), context.getClickedPos().relative(towards));
        return defaultBlockState().setValue(FACING, CraneRailBlock.continuous(backing, towards)
                ? towards : context.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override public BridgeCraneEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BridgeCraneEntity(pos, state);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var node = TransportBlockEntity.present(level, pos);
        int delay = node instanceof BridgeCraneEntity crane ? crane.step(level) : OverheadTravel.PERIOD;
        if (node == null || !node.isRemoved()) level.scheduleTick(pos, this, delay);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return TransportBlockEntity.present(level, pos) instanceof BridgeCraneEntity crane
                ? crane.readout() : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty()) return InteractionResult.PASS;
        boolean setting = player.isSecondaryUseActive();
        if (!TransportBlock.canUseTransport(level, pos, player, setting) || !hit.getBlockPos().equals(pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(TransportBlockEntity.present(server, pos) instanceof BridgeCraneEntity crane)
                    || crane.getBlockState() != state) return InteractionResult.FAIL;
            var sample = CraneManifest.sample(player.getOffhandItem());
            if (sample == null && setting) {
                player.sendOverlayMessage(Component.translatable("status.veilmatics.crane.plain"));
            } else {
                if (setting && sample != null) crane.sample(server, sample);
                player.sendOverlayMessage(crane.readout());
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction face) {
        return level.getBlockEntity(pos) instanceof BridgeCraneEntity crane ? crane.travel().signal() : 0;
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        ComparatorOutput.updateTransport(level, pos, this);
    }
}
