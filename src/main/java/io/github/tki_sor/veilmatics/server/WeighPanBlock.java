package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/// The raised brass rail sets the stop. The low plate handles real freight.
/// Neither action opens a screen or interprets an item's type as a filter.
public final class WeighPanBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACE = BlockStateProperties.HORIZONTAL_FACING;
    private static final String TAG = "status.veilmatics.weigh_pan.";
    private static final VoxelShape PLATE = Block.box(0, 0, 0, 16, 8, 16);
    private static final VoxelShape NORTH = Shapes.or(PLATE, Block.box(1, 8, 12, 15, 13, 16));
    private static final VoxelShape SOUTH = Shapes.or(PLATE, Block.box(1, 8, 0, 15, 13, 4));
    private static final VoxelShape EAST  = Shapes.or(PLATE, Block.box(0, 8, 1, 4, 13, 15));
    private static final VoxelShape WEST  = Shapes.or(PLATE, Block.box(12, 8, 1, 16, 13, 15));

    public WeighPanBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACE, Direction.SOUTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACE, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACE, rotation.rotate(state.getValue(FACE)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACE)));
    }

    @Override public WeighPanEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WeighPanEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext hit) {
        return switch (state.getValue(FACE)) {
            case NORTH -> NORTH;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            default -> EAST;
        };
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level world, BlockPos pos, Direction output) {
        return world.getBlockEntity(pos) instanceof WeighPanEntity pan ? pan.signal() : 0;
    }

    @Override protected void tick(BlockState state, ServerLevel server, BlockPos pos, RandomSource random) {
        if (server.getBlockEntity(pos) instanceof WeighPanEntity pan) pan.publish(server);
    }

    private static Component count(WeighPanEntity pan) {
        var stock = pan.getItem(0);
        if (stock.isEmpty()) return Component.translatable(TAG + "empty", pan.limit());
        return Component.translatable(TAG + (pan.room() == 0 ? "full" : "load"),
                stock.getHoverName(), stock.getCount(), pan.stop());
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof WeighPanEntity pan && pan.active(level)
                ? count(pan) : state.getBlock().getName();
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || player.isSecondaryUseActive() || held.is(ContentRegistry.POWER_PROBE.get()))
            return InteractionResult.PASS;
        if (!held.isEmpty()) return apply(level, pos, player, hit);
        return super.useItemOn(held, state, level, pos, player, hand, hit);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        return apply(level, pos, player, hit);
    }

    private static InteractionResult apply(Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.mayBuild() || player.isSpectator() || !player.isAlive() || player.level() != level
                || !pos.equals(hit.getBlockPos()) || !player.isWithinBlockInteractionRange(pos, 0)
                || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(server.getBlockEntity(pos) instanceof WeighPanEntity pan) || !pan.active(server))
            return InteractionResult.FAIL;
        var hand = player.getMainHandItem();
        var before = pan.getItem(0);
        boolean dial = hit.getLocation().y() > pos.getY() + .501;
        if (dial) {
            int target = hand.isEmpty() ? pan.nextMark() : Math.min(hand.getCount(), WeighPanEntity.MAX);
            if (!pan.setLimit(target)) {
                player.sendOverlayMessage(Component.translatable(TAG + "clear", before.getCount()));
                return InteractionResult.SUCCESS;
            }
            player.sendOverlayMessage(Component.translatable(TAG + "stop", target));
            server.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .34F, .8F + .01F * target);
        } else if (hand.isEmpty() && !before.isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, pan.removeItem(0, before.getCount()));
            player.getInventory().setChanged();
            server.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, .4F, .85F);
        } else if (pan.canPlaceItem(0, hand)) {
            int taken = Math.min(hand.getCount(), pan.getMaxStackSize(hand) - before.getCount());
            var incoming = hand.copyWithCount(before.getCount() + taken);
            hand.shrink(taken);
            pan.setItem(0, incoming);
            player.getInventory().setChanged();
            player.sendOverlayMessage(count(pan));
            server.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, .4F, 1.06F);
        } else player.sendOverlayMessage(count(pan));
        return InteractionResult.SUCCESS;
    }
}
