package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// Two real 27-slot containers worth of capacity; no manifest to reconcile.
/// Players can open each floor with the standard six-row menu. The enclosed
/// trays travel on the stacker's guide instead of being open hopper ports.
public final class PalletRackEntity extends BaseContainerBlockEntity implements WorldlyContainer {
    public static final int SLOTS = 54;
    private static final int[] CLOSED = {};
    private NonNullList<ItemStack> goods = NonNullList.withSize(SLOTS, ItemStack.EMPTY);

    public PalletRackEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.PALLET_STORE.get(), pos, state);
    }

    @Override protected Component getDefaultName() { return getBlockState().getBlock().getName(); }
    @Override protected NonNullList<ItemStack> getItems() { return goods; }
    @Override protected void setItems(NonNullList<ItemStack> items) { goods = items; }
    @Override public int getContainerSize() { return SLOTS; }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return ChestMenu.sixRows(id, player, this);
    }

    @Override public int[] getSlotsForFace(Direction face) { return CLOSED; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack item, Direction face) { return false; }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack item, Direction face) { return false; }

    @Override
    public void clearContent() {
        if (isEmpty()) return;
        super.clearContent();
        setChanged();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        syncPallets();
    }

    @Override
    public void setChanged() {
        super.setChanged();
        syncPallets();
    }

    private void syncPallets() {
        if (!(level instanceof ServerLevel server) || isRemoved() || !server.hasChunkAt(worldPosition)
                || server.getBlockEntity(worldPosition) != this) return;
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof PalletRackBlock)) return;
        int signal = AbstractContainerMenu.getRedstoneSignalFromContainer(this);
        int trays = (signal + 4) / 5;
        if (state.getValue(PalletRackBlock.BAYS) != trays)
            server.setBlock(worldPosition, state.setValue(PalletRackBlock.BAYS, trays), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        goods = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(input, goods);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, goods);
    }
}
