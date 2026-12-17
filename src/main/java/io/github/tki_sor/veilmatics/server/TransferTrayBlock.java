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
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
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

/// Low freight interface. The physical three-by-three deck is the same
/// inventory as the vanilla menu, in reading order from its brass lip.
public class TransferTrayBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACE = BlockStateProperties.HORIZONTAL_FACING;

    private static final VoxelShape DECK = Block.box(0, 0, 0, 16, 4, 16);

    public TransferTrayBlock(Properties properties) {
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

    @Override public TransferTrayEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TransferTrayEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return DECK;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return AbstractContainerMenu.getRedstoneSignalFromBlockEntity(level.getBlockEntity(pos));
    }

    @Override protected void tick(BlockState state, ServerLevel server, BlockPos pos, RandomSource random) {
        if (server.getBlockEntity(pos) instanceof TransferTrayEntity tray) tray.publish(server);
    }

    public static int surface(BlockState state) {
        return state.getBlock() instanceof JigTableBlock ? 12 : state.getBlock() instanceof LocatorTableBlock ? 10 : 4;
    }

    static int slot(BlockState state, BlockPos pos, BlockHitResult hit) {
        if (hit.getDirection() != Direction.UP || !hit.getBlockPos().equals(pos)) return -1;
        var point = hit.getLocation();
        if (Math.abs(point.y() - pos.getY() - surface(state) / 16D) > .005D) return -1;
        double x = point.x() - pos.getX() - .5D;
        double z = point.z() - pos.getZ() - .5D;
        var face = state.getValue(FACE);
        var right = face.getCounterClockWise();
        int col = (int) Math.floor(1.5D + 4 * (x * right.getStepX() + z * right.getStepZ()));
        int row = (int) Math.floor(1.5D + 4 * (x * face.getStepX() + z * face.getStepZ()));
        return col < 0 || col > 2 || row < 0 || row > 2 ? -1 : row * 3 + col;
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (held.is(ContentRegistry.POWER_PROBE.get()) || player.isSecondaryUseActive()) return InteractionResult.PASS;
        if (state.getBlock() instanceof LocatorTableBlock && hit.getDirection() == Direction.UP
                && held.is(ContentRegistry.ASSEMBLY_GANTRY_ITEM.get())) return InteractionResult.PASS;
        if (hand == InteractionHand.MAIN_HAND && !held.isEmpty()) return touch(state, level, pos, player, hit);
        return super.useItemOn(held, state, level, pos, player, hand, hit);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                        BlockHitResult hit) {
        return touch(state, level, pos, player, hit);
    }

    private static InteractionResult touch(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!player.isWithinBlockInteractionRange(pos, 0.0) || !server.mayInteract(player, pos)
                || !(server.getBlockEntity(pos) instanceof TransferTrayEntity tray) || tray.getBlockState() != state)
            return InteractionResult.FAIL;
        int index = slot(state, pos, hit);
        if (PickerArmBlock.learn(server, player, tray, index)) return InteractionResult.SUCCESS;
        if (index >= 0 && player.mayBuild() && !player.isSecondaryUseActive() && !player.isSpectator()
                && tray.active(server)) {
            ItemStack hand = player.getMainHandItem(), before = tray.getItem(index);
            boolean take = hand.isEmpty() && !before.isEmpty();
            if (take) {
                player.setItemInHand(InteractionHand.MAIN_HAND, tray.removeItem(index, before.getCount()));
            } else if (!hand.isEmpty() && tray.canPlaceItem(index, hand)
                    && (before.isEmpty() || ItemStack.isSameItemSameComponents(hand, before))
                    && before.getCount() < tray.getMaxStackSize(hand)) {
                int amount = Math.min(hand.getCount(), tray.getMaxStackSize(hand) - before.getCount());
                ItemStack after = hand.copyWithCount(amount + before.getCount());
                hand.shrink(amount);
                tray.setItem(index, after);
            } else {
                return open(server, player, tray);
            }
            tray.setChanged();
            player.getInventory().setChanged();
            server.playSound(null, pos, take ? SoundEvents.ITEM_FRAME_REMOVE_ITEM : SoundEvents.ITEM_FRAME_ADD_ITEM,
                    SoundSource.BLOCKS, .43F, .92F + .024F * index);
            PiglinAi.angerNearbyPiglins(server, player, true);
            return InteractionResult.SUCCESS;
        }
        return open(server, player, tray);
    }

    private static InteractionResult open(ServerLevel server, Player player, TransferTrayEntity tray) {
        if (player.openMenu(tray).isPresent()) PiglinAi.angerNearbyPiglins(server, player, true);
        return InteractionResult.SUCCESS;
    }
}
