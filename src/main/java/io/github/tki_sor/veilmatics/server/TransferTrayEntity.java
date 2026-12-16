package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// Nine open stock positions. Only the material silhouette and one of three
/// pile heights leave the server: never a crate's contents, a signed order,
/// a name, an individual parcel manifest, or arbitrary item components.
public class TransferTrayEntity extends BaseContainerBlockEntity {
    public static final int SLOTS = 9;
    private static final String[] LABELS = {"a", "b", "c", "d", "e", "f", "g", "h", "i"};
    private final Item[] marks = new Item[SLOTS];
    private NonNullList<ItemStack> goods = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private int heights;
    private static final long[] READY = {};
    private static final int SETTLE = 6;

    /// Client-only: null before tracking, READY until the first change.
    private long[] contacts;
    private long lastContact;

    public TransferTrayEntity(BlockPos pos, BlockState state) {
        this(ContentRegistry.TRAY_CELLS.get(), pos, state);
    }

    TransferTrayEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        java.util.Arrays.fill(marks, Items.AIR);
    }

    @Override protected Component getDefaultName() { return getBlockState().getBlock().getName(); }
    @Override protected NonNullList<ItemStack> getItems() { return goods; }
    @Override protected void setItems(NonNullList<ItemStack> items) { goods = items; }
    @Override public int getContainerSize() { return SLOTS; }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return new DispenserMenu(id, player, this);
    }

    public Item mark(int slot) { return marks[slot]; }

    public int height(int slot) { return (heights >> (slot * 2)) & 3; }
    public boolean occupied() { return heights != 0; }
    public boolean settling(long now) {
        return lastContact != 0 && now + 1 - lastContact < SETTLE;
    }

    /// A plate yields to an arrival and springs back as its upper layer leaves.
    public float contact(int slot, long now, float partial) {
        if (contacts == null || contacts == READY) return 0;
        long at = contacts[slot];
        long age = now + 1 - Math.abs(at);
        if (at == 0 || age < 0 || age >= SETTLE) return 0;
        float rest = 1F - (age + partial) / SETTLE;
        return at > 0 ? rest : -rest;
    }

    boolean active(ServerLevel server) {
        return level == server && !isRemoved() && !isLocked() && getBlockState().getBlock() instanceof TransferTrayBlock
                && TransportBlockEntity.available(server, worldPosition)
                && TransportBlockEntity.present(server, worldPosition) == this;
    }

    @Override public void setChanged() {
        super.setChanged();
        // One callback for a whole delivery, even for a mixed bag of parts.
        if (level instanceof ServerLevel server && !isRemoved() && server.hasChunkAt(worldPosition)
                && server.getBlockEntity(worldPosition) == this)
            server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    private int pile(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        if (stack.getCount() == 1)
            return getType() == ContentRegistry.TRAY_CELLS.get() && getMaxStackSize(stack) == 1 ? 3 : 1;
        return stack.getCount() >= getMaxStackSize(stack) ? 3 : 2;
    }

    void publish(ServerLevel server) {
        boolean sealed = isLocked(), changed = false;
        int next = 0;
        for (int i = 0; i < SLOTS; i++) {
            ItemStack stack = sealed ? ItemStack.EMPTY : getItem(i);
            Item item = stack.isEmpty() ? Items.AIR : stack.getItem();
            if (marks[i] != item) {
                marks[i] = item;
                changed = true;
            }
            next |= pile(stack) << (i * 2);
        }
        if (changed || next != heights) {
            heights = next;
            BlockState state = getBlockState();
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        // Return the same completed snapshot to new watchers and to a
        // broadcast. Mid-tick insert/remove pairs must never strand an icon.
        if (!isLocked()) for (int i = 0; i < SLOTS; i++) {
            if (marks[i] != Items.AIR) tag.putString(LABELS[i], BuiltInRegistries.ITEM.getKey(marks[i]).toString());
        }
        tag.putInt("display", isLocked() ? 0 : heights);
        return tag;
    }

    @Override protected void loadAdditional(ValueInput input) {
        int display = input.getIntOr("display", -1);
        if (display >= 0) {
            long stamp = level == null ? 0 : level.getGameTime() + 1;
            for (int i = 0; i < SLOTS; i++) {
                int tier = (display >> (i * 2)) & 3;
                var sample = tier == 0 ? Items.AIR : input.read(LABELS[i], Identifier.CODEC)
                        .flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
                if (contacts != null && (sample != marks[i] || tier != height(i))) {
                    if (sample == Items.AIR) {
                        if (contacts != READY) contacts[i] = 0;
                    } else {
                        if (contacts == READY) contacts = new long[SLOTS];
                        lastContact = stamp;
                        contacts[i] = marks[i] != sample || tier > height(i) ? stamp : -stamp;
                    }
                }
                marks[i] = sample;
            }
            heights = display;
            if (contacts == null && getType() == ContentRegistry.TRAY_CELLS.get()) contacts = READY;
            return;
        }
        super.loadAdditional(input);
        goods = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(input, goods);
        // Start a newly tracked chunk from the actual saved stock.
        heights = 0;
        for (int i = 0; i < SLOTS; i++) {
            ItemStack stack = isLocked() ? ItemStack.EMPTY : goods.get(i);
            marks[i] = stack.isEmpty() ? Items.AIR : stack.getItem();
            heights |= pile(stack) << (i * 2);
        }
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, goods);
    }
}
