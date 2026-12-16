package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.DispatchWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// There is no auxiliary inventory. A waiting belt pays for one real item only
/// after it has a free seat, rechecking the store on the server thread.
public final class StockGateEntity extends BlockEntity {
    private static final String STATUS = "status.veilmatics.stock_gate.";
    public enum Phase { BLANK, UNLINKED, LOW, FILLING, READY, PAUSED }

    private Item item = Items.AIR;
    private DispatchWindow order = DispatchWindow.EMPTY;
    private Phase phase = Phase.BLANK;
    private int marks;
    private long lastDispatch = Long.MIN_VALUE;
    private Direction outlet = Direction.NORTH;

    public StockGateEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.STOCK_GATE_ENTITY.get(), pos, state);
    }

    public Item sample() { return item; }
    public Phase phase() { return phase; }
    /// Mirror the gate's latest exact measurement; signs do not reopen its inventory.
    private int dialQuantity = -1;
    int dialQuantity() { return dialQuantity; }
    public int dialReserve() { return order.reserve(); }
    public int marks() { return marks; }
    public int lot() { return order.batch(); }
    public int pending() { return order.pending(); }
    public long lastDispatch() { return lastDispatch; }
    public Direction outlet() { return outlet; }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && item != Items.AIR) wake(server);
    }

    private void wake(ServerLevel server) {
        var block = getBlockState().getBlock();
        if (!server.getBlockTicks().hasScheduledTick(worldPosition, block))
            server.scheduleTick(worldPosition, block, 20);
    }

    void select(ServerLevel server, ItemStack stack) {
        if (stack.isEmpty()) {
            if (item == Items.AIR) return;
            order = order.nextBatch();
        } else {
            if (item == stack.getItem() && order.reserve() == stack.getCount()) return;
            item = stack.getItem();
            order = order.retarget(stack.getCount());
        }
        refresh(server, true);
    }

    void reorient(ServerLevel server) {
        order = order.retarget(order.reserve());
        lastDispatch = Long.MIN_VALUE;
        refresh(server, true);
    }

    void refresh(ServerLevel server, boolean forced) {
        if (item == Items.AIR) return;
        var source = sourcePos();
        update(server, inspect(server, source).stock(), forced);
        wake(server);
    }

    private BlockPos sourcePos() {
        return worldPosition.relative(getBlockState().getValue(StockGateBlock.SOURCE));
    }

    private record Stock(@Nullable Container box, int stock, int slot) {
        static final Stock OFFLINE = new Stock(null, -1, -1);
    }

    private Stock inspect(ServerLevel server, BlockPos source) {
        if (isRemoved() || getLevel() != server || item == Items.AIR
                || !server.isAreaLoaded(worldPosition, 1)
                || TransportBlockEntity.present(server, worldPosition) != this) return Stock.OFFLINE;
        var box = TransportBlockEntity.storage(server, TransportBlockEntity.present(server, source));
        if (box == null) return Stock.OFFLINE;
        int count = 0, first = -1;
        for (int i = 0; i < box.getContainerSize(); i++) {
            var stack = box.getItem(i);
            if (stack.isEmpty() || !stack.is(item) || !stack.getComponentsPatch().isEmpty()) continue;
            if (first < 0) first = i;
            count += stack.getCount();
        }
        return new Stock(box, count, first);
    }

    private Phase phase(ServerLevel server, int count) {
        if (item == Items.AIR) return Phase.BLANK;
        if (count < 0) return Phase.UNLINKED;
        if (server.hasNeighborSignal(worldPosition)) return Phase.PAUSED;
        if (count < order.reserve()) return Phase.LOW;
        return order.canRelease(count) ? Phase.READY : Phase.FILLING;
    }

    private void update(ServerLevel server, int count, boolean forced) {
        dialQuantity = count;
        var current = phase(server, count);
        int next = count < 0 ? 0 : order.graduations(count);
        if (!forced && phase == current && marks == next) return;
        phase = current;
        marks = next;
        if (forced) server.blockEntityChanged(worldPosition);
        var state = getBlockState();
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    private boolean matches(Direction exit, @Nullable Item requested) {
        return item != Items.AIR && (requested == null || requested == item)
                && exit != getBlockState().getValue(StockGateBlock.SOURCE);
    }

    String intake(ServerLevel server, Direction exit, @Nullable Item requested) {
        if (!matches(exit, requested)) return "filtered";
        int stock = inspect(server, sourcePos()).stock();
        if (stock < 0) return "unavailable";
        return phase(server, stock) == Phase.READY ? "stock" : "empty";
    }

    ItemStack take(ServerLevel server, Direction exit, @Nullable Item requested) {
        if (!matches(exit, requested)) return ItemStack.EMPTY;
        var source = sourcePos();
        var supply = inspect(server, source);
        var box = supply.box();
        int slot = supply.slot();
        if (box == null || slot < 0 || phase(server, supply.stock()) != Phase.READY
                || !ComparatorOutput.canSetItem(server, source, box, slot)) {
            update(server, supply.stock(), false);
            return ItemStack.EMPTY;
        }
        var stack = box.getItem(slot);
        var result = stack.copyWithCount(1);
        box.setItem(slot, stack.copyWithCount(stack.getCount() - 1));
        order = order.released();
        outlet = exit;
        lastDispatch = server.getGameTime();
        update(server, supply.stock() - 1, true);
        return result;
    }

    Component read(ServerLevel server) {
        if (item == Items.AIR) return Component.translatable(STATUS + "blank");
        int count = inspect(server, sourcePos()).stock();
        String message = switch (phase(server, count)) {
            case BLANK -> "blank";
            case UNLINKED -> "unlinked";
            case LOW -> "low";
            case FILLING -> "filling";
            case READY -> order.pending() == 0 ? "ready" : "sending";
            case PAUSED -> "paused";
        };
        return Component.translatable(STATUS + message, new ItemStack(item).getHoverName(), Math.max(0, count),
                order.reserve(), order.batch(), order.required(), order.reserve() + order.required());
    }

    boolean installStop(Item kind, int reserve, int batch) {
        var setting = new DispatchWindow(reserve, batch, 0);
        if (setting.reserve() != reserve || setting.batch() != batch) return false;
        item = kind;
        order = setting;
        return true;
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (item == Items.AIR) return;
        output.store("sample", Identifier.CODEC, BuiltInRegistries.ITEM.getKey(item));
        output.putInt("reserve", order.reserve());
        output.putInt("batch", order.batch());
        output.putInt("remaining", order.pending());
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        item = input.read("sample", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
        order = new DispatchWindow(input.getIntOr("reserve", 0), input.getIntOr("batch", 1), input.getIntOr("remaining", 0));
        int mode = input.getIntOr("mode", 0);
        phase = mode >= 0 && mode < Phase.values().length ? Phase.values()[mode] : Phase.BLANK;
        marks = Math.clamp(input.getIntOr("marks", 0), 0, 8);
        lastDispatch = input.getLongOr("stroke", Long.MIN_VALUE);
        outlet = input.read("outlet", Direction.CODEC).orElse(Direction.NORTH);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = saveCustomOnly(registries);
        tag.putInt("mode", phase.ordinal());
        tag.putInt("marks", marks);
        if (lastDispatch != Long.MIN_VALUE) {
            tag.putLong("stroke", lastDispatch);
            tag.putString("outlet", outlet.getSerializedName());
        }
        return tag;
    }
}
