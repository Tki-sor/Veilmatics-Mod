package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/// Each floor remains an independent, manually accessible store even if the
/// stacker below is removed. The comparator and the pallets read the same stock.
public final class PalletRackBlock extends PalletFrameBlock {
    public static final IntegerProperty BAYS = IntegerProperty.create("bays", 0, 3);

    public PalletRackBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BAYS, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BAYS);
    }

    @Override
    public PalletRackEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PalletRackEntity(pos, state);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return AbstractContainerMenu.getRedstoneSignalFromBlockEntity(level.getBlockEntity(pos));
    }

    private static boolean onTag(BlockPos pos, BlockState state, BlockHitResult hit) {
        Direction side = state.getValue(FACE);
        if (hit.getDirection() != side || !hit.getBlockPos().equals(pos)) return false;
        var location = hit.getLocation();
        double h = location.y() - pos.getY();
        double along = side.getAxis() == Direction.Axis.X
                ? location.z() - pos.getZ() : location.x() - pos.getX();
        return h >= 10.0 / 16 && h <= 1 && along >= 2.0 / 16 && along <= 14.0 / 16;
    }

    private static InteractionResult label(Level level, BlockPos pos, Player player, ItemStack sample) {
        if (!player.mayBuild() || player.isSpectator() || !player.isWithinBlockInteractionRange(pos, 0.0)
                || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            var label = ParcelItem.manifest(sample);
            if (label == null && sample.is(ContentRegistry.PARCEL.get())) return InteractionResult.FAIL;
            var material = label != null ? label.material().value() : sample.isEmpty() ? Items.AIR : sample.getItem();
            if (!(server.getBlockEntity(pos) instanceof PalletRackEntity rack)
                    || !rack.label(server, material)) return InteractionResult.FAIL;
            server.playSound(null, pos, sample.isEmpty() ? SoundEvents.ITEM_FRAME_REMOVE_ITEM
                    : SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, .45F, 1.1F);
            player.sendOverlayMessage(sample.isEmpty() ? Component.translatable("status.veilmatics.rack.open")
                    : Component.translatable("status.veilmatics.rack.pinned",
                            material.getDefaultInstance().getHoverName()));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack item, BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        // The top deck takes the next floor without opening a menu first.
        if (item.is(ContentRegistry.PALLET_RACK_ITEM.get()) && hit.getDirection() == Direction.UP)
            return InteractionResult.PASS;
        if (hand == InteractionHand.MAIN_HAND && !player.isSecondaryUseActive() && !item.isEmpty()
                && !item.is(ContentRegistry.POWER_PROBE.get()) && onTag(pos, state, hit))
            return label(level, pos, player, item);
        return super.useItemOn(item, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                BlockHitResult hit) {
        if (onTag(pos, state, hit) && player.getMainHandItem().isEmpty() && !player.isSecondaryUseActive()
                && level.getBlockEntity(pos) instanceof PalletRackEntity bay && bay.tag() != Items.AIR)
            return label(level, pos, player, ItemStack.EMPTY);
        if (level instanceof ServerLevel server && server.getBlockEntity(pos) instanceof PalletRackEntity rack) {
            if (player.openMenu(rack).isPresent()) PiglinAi.angerNearbyPiglins(server, player, true);
        }
        return InteractionResult.SUCCESS;
    }
}
