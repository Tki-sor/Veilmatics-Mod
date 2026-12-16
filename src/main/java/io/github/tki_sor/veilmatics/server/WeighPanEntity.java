package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.WeighLot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// A physical, open receiving pan, not a filter or a second view onto a chest.
/// Every carrier sees the same single landing slot, even while another item is
/// in flight. A carrier must ask for room again at the moment of delivery.
public final class WeighPanEntity extends BlockEntity implements Container {
    public static final int DEFAULT = 8, MAX = 64;
    private int limit = DEFAULT;
    private ItemStack goods = ItemStack.EMPTY;

    // Just the public silhouette, count and effective end stop. Custom names,
    // components, order sheets and container contents stay on the server.
    private Item silhouette = Items.AIR;
    private int count, span = DEFAULT, setting = DEFAULT;
    private float start;
    private int previousCount;
    private long changedAt = -100;
    private boolean sampled;
    private @Nullable Direction belt;

    public WeighPanEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.WEIGH_PAN_BED.get(), pos, state);
    }

    public int limit() { return limit; }
    public int room() { return Math.max(0, stop() - goods.getCount()); }
    public int stop() { return goods.isEmpty() ? limit : getMaxStackSize(goods); }
    public int signal() {
        return WeighLot.signal(goods.getCount(), stop());
    }

    boolean active(ServerLevel server) {
        return level == server && !isRemoved() && getBlockState().is(ContentRegistry.WEIGH_PAN.get())
                && TransportBlockEntity.available(server, worldPosition)
                && TransportBlockEntity.present(server, worldPosition) == this
                && getBlockState() == server.getBlockState(worldPosition);
    }

    /// Do not trim stock to fit a new setting. If a downstream belt is
    /// already pulling, the operator can set a smaller lot once it clears.
    public boolean setLimit(int value) {
        if (value < 1 || value > MAX || value < goods.getCount()) return false;
        if (limit != value) {
            limit = value;
            setChanged();
        }
        return true;
    }

    int nextMark() {
        int first = Math.max(1, goods.getCount());
        int power = Integer.highestOneBit(limit) * 2;
        if (power <= MAX) return power;
        return first;
    }

    @Override public int getContainerSize() { return 1; }
    @Override public int getMaxStackSize() { return limit; }
    @Override public boolean isEmpty() { return goods.isEmpty(); }
    @Override public ItemStack getItem(int slot) { return slot == 0 ? goods : ItemStack.EMPTY; }
    @Override public boolean stillValid(Player player) { return Container.stillValidBlockEntity(this, player); }

    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == 0 && !stack.isEmpty() && goods.getCount() < getMaxStackSize(stack)
                && (goods.isEmpty() || ItemStack.isSameItemSameComponents(stack, goods));
    }

    @Override public ItemStack removeItem(int slot, int amount) {
        if (slot != 0 || goods.isEmpty() || amount <= 0) return ItemStack.EMPTY;
        var part = goods.split(amount);
        setChanged();
        return part;
    }

    @Override public ItemStack removeItemNoUpdate(int slot) {
        if (slot != 0) return ItemStack.EMPTY;
        var stack = goods;
        goods = ItemStack.EMPTY;
        return stack;
    }

    @Override public void setItem(int slot, ItemStack stack) {
        if (slot != 0) return;
        // Standard inventory writers check both capacity and stacking. Do not
        // silently destroy any excess introduced by an editor or an old save.
        goods = stack;
        setChanged();
    }

    @Override public void clearContent() { setItem(0, ItemStack.EMPTY); }

    @Override public void setChanged() {
        belt = null;
        super.setChanged();
        if (level instanceof ServerLevel server && active(server))
            server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    /// Remember the winning belt only after the slot actually took its unit.
    /// A subsequent withdrawal, a hand load or another carrier cancels it.
    void fromBelt(Direction inlet) {
        if (inlet.getAxis().isHorizontal()) belt = inlet;
    }

    public @Nullable Direction inlet(long now) {
        return now >= changedAt && now - changedAt < 3 ? belt : null;
    }

    public float stroke(long now, float partial) {
        return Math.clamp((now - changedAt + partial) / 3F, 0, 1);
    }

    private boolean capture() {
        var icon = goods.isEmpty() ? Items.AIR : goods.getItem();
        int pieces = goods.getCount(), max = stop();
        if (silhouette == icon && count == pieces && max == span && setting == limit) return false;
        silhouette = icon;
        count = pieces;
        span = max;
        setting = limit;
        return true;
    }

    void publish(ServerLevel server) {
        if (!capture()) return;
        var state = getBlockState();
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    public Item silhouette() { return silhouette; }
    public int count() { return count; }
    public int span() { return span; }
    public int setting() { return setting; }

    /// Rendering reads a damped mechanical stroke, never the other way around.
    public float compression(long now, float partial) {
        float end = Math.min(1, count / (float) span);
        float t = settling(now, partial);
        return t == 1 ? end : start + (end - start) * t;
    }

    /// The load shoe and the weighing plate follow the same existing sample.
    public int previousCount() { return previousCount; }

    public float settling(long now, float partial) {
        if (!sampled || now < changedAt || now - changedAt >= 5) return 1;
        float t = Math.clamp((now - changedAt + partial) * .2F, 0, 1);
        return t * (2 - t);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("pan_reading", count);
        // A two-bit hint on a reading we were already sending. No inventory,
        // motion ticker or save data; a fresh chunk always starts settled.
        if (belt != null && count > 0) tag.putByte("feed", (byte) belt.get2DDataValue());
        tag.putInt("span", span);
        tag.putInt("end_stop", setting);
        if (silhouette != Items.AIR) tag.putString("article", BuiltInRegistries.ITEM.getKey(silhouette).toString());
        return tag;
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("end_stop", limit);
        output.store("stock", ItemStack.OPTIONAL_CODEC, goods);
    }

    @Override protected void loadAdditional(ValueInput input) {
        int measured = input.getIntOr("pan_reading", -1);
        int target = Math.clamp(input.getIntOr("end_stop", DEFAULT), 1, MAX);
        if (measured >= 0) {
            long now = level == null ? 0 : level.getGameTime();
            int source = input.getIntOr("feed", -1);
            belt = sampled && measured > count && source >= 0 && source < 4
                    ? Direction.from2DDataValue(source) : null;
            previousCount = count;
            start = compression(now, 0);
            changedAt = sampled ? now : now - 5;
            sampled = true;
            count = Math.min(99, measured);
            span = Math.clamp(input.getIntOr("span", target), 1, MAX);
            limit = setting = target;
            silhouette = count == 0 ? Items.AIR : input.read("article", Identifier.CODEC)
                    .flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
            return;
        }
        super.loadAdditional(input);
        belt = null;
        limit = target;
        goods = input.read("stock", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        capture();
    }
}
