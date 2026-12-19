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
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.redstone.Orientation;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A rail-end buffer. No minecart coremod: a wagon can always be broken,
/// pushed away or opened, and its chest is its only in-transit inventory.
public final class ShuttleDockBlock extends BaseEntityBlock implements PowerInlet, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape BODY = box(0, 0, 0, 16, 16, 16);

    public ShuttleDockBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override public boolean acceptsPower(BlockState state, Direction face) {
        return face != Direction.UP && face.getAxis() != state.getValue(FACING).getAxis();
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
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
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override public ShuttleDockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ShuttleDockEntity(pos, state);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
            @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server) WaysideLoaderBlock.wake(server, pos.above(), 1);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(level, pos) instanceof ShuttleDockEntity dock) dock.advance(level);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return TransportBlockEntity.present(level, pos) instanceof ShuttleDockEntity dock
                ? dock.readout() : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        boolean toggle = stack.is(Items.POWERED_RAIL) && !player.isSecondaryUseActive();
        if (hand != InteractionHand.MAIN_HAND || !toggle && !stack.isEmpty()) return InteractionResult.PASS;
        boolean sampling = player.isSecondaryUseActive();
        if (!TransportBlock.canUseTransport(level, pos, player, true) || !hit.getBlockPos().equals(pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(TransportBlockEntity.present(server, pos) instanceof ShuttleDockEntity dock)
                    || dock.getBlockState() != state) return InteractionResult.FAIL;
            if(stack.isEmpty()&&!sampling&&dock.tippler.pointAtObstacle(server,player)){
                player.sendOverlayMessage(dock.tippler.status());return InteractionResult.SUCCESS;
            }
            if(stack.isEmpty() && sampling && dock.recoverTippler(server)){
                player.sendOverlayMessage(Component.translatable("status.veilmatics.tippler.reset"));
                return InteractionResult.SUCCESS;
            }
            if(dock.tippler.active()){
                player.sendOverlayMessage(dock.tippler.status());
                return InteractionResult.SUCCESS;
            }
            player.sendOverlayMessage(toggle ? dock.toggleReturn(server)
                    : dock.set(server, sampling, player.getOffhandItem()));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction face) {
        return level.getBlockEntity(pos) instanceof ShuttleDockEntity dock ? dock.signal() : 0;
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        ComparatorOutput.updateTransport(level, pos, this);
    }
}
