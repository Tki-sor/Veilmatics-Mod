package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// Two real 27-slot containers worth of capacity; no manifest to reconcile.
/// Players can open each floor with the standard six-row menu. The enclosed
/// trays travel on the stacker's guide instead of being open hopper ports.
public final class PalletRackEntity extends BaseContainerBlockEntity implements WorldlyContainer {
    public static final int SLOTS = 54;
    private static final int[] CLOSED = {};
    private Item tag = Items.AIR;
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

    /// The brass tag is an admission rule, not an inventory snapshot. A
    /// retagged bay must still let the old material out (including by hand).
    public Item tag() { return tag; }

    boolean label(ServerLevel server, Item material) {
        if (level != server || isRemoved() || isLocked() || !server.hasChunkAt(worldPosition)
                || server.getBlockEntity(worldPosition) != this) return false;
        if (tag != material) {
            tag = material;
            super.setChanged();
            BlockState state = getBlockState();
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
        return true;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack cargo) {
        return slot >= 0 && slot < SLOTS && !isLocked() && (tag == Items.AIR || ParcelItem.carries(cargo, tag));
    }

    /// Prefer filling a matching stack. Do not reserve a particular slot:
    /// a player can still move or lock stock while the fork is in transit.
    int freeSlot(ItemStack cargo) {
        if (!canPlaceItem(0, cargo)) return -1;
        int vacant = -1;
        for (int slot = 0; slot < SLOTS; slot++) {
            var stored = goods.get(slot);
            if (stored.isEmpty()) {
                if (vacant < 0) vacant = slot;
            } else if (ItemStack.isSameItemSameComponents(stored, cargo)
                    && stored.getCount() < getMaxStackSize(stored)) return slot;
        }
        return vacant;
    }

    int pickSlot(@Nullable Item sample, int pieces) {
        if (isLocked()) return -1;
        for (int slot = 0; slot < SLOTS; slot++) {
            var stored = goods.get(slot);
            if (stored.isEmpty()) continue;
            // A loose order must never send a sealed load to a bare machine.
            if (sample == null || (pieces == 0 ? stored.is(sample) && stored.getComponentsPatch().isEmpty()
                    : ParcelItem.exact(stored, sample, pieces))) return slot;
        }
        return -1;
    }

    void unload(ItemStack fork) {
        boolean changed = false;
        while (!fork.isEmpty()) {
            int slot = freeSlot(fork);
            if (slot < 0) break;
            var old = goods.get(slot);
            int add = Math.min(fork.getCount(), getMaxStackSize(fork) - old.getCount());
            if (add <= 0) break;
            goods.set(slot, fork.copyWithCount(old.getCount() + add));
            fork.shrink(add);
            changed = true;
        }
        if (changed) setChanged();
    }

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
        // Three physical pallets share the three roof notches. The final
        // brass latch seats only at a full comparator reading, never at 11/15.
        // onLoad recalibrates old shelf displays without a ticker or new data.
        int trays = signal == 0 ? 0 : signal == 15 ? 3 : signal >= 8 ? 2 : 1;
        if (state.getValue(PalletRackBlock.BAYS) != trays)
            server.setBlock(worldPosition, state.setValue(PalletRackBlock.BAYS, trays), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        tag = input.read("bay_tag", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
        goods = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(input, goods);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (tag != Items.AIR) output.store("bay_tag", Identifier.CODEC, BuiltInRegistries.ITEM.getKey(tag));
        ContainerHelper.saveAllItems(output, goods);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var view = new CompoundTag();
        // A blank sign must also have a non-empty payload when clearing it.
        view.putString("bay_tag", BuiltInRegistries.ITEM.getKey(tag).toString());
        return view;
    }
}
