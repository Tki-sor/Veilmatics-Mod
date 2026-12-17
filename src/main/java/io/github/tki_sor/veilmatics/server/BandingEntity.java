package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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
import net.minecraft.world.InteractionHand;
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

import static io.github.tki_sor.veilmatics.simulation.BandingCycle.*;

/// One roller bed, one physical stack, no duplicate input/output inventories.
/// The press only replaces that stack after both half-strokes have been paid.
public final class BandingEntity extends BlockEntity {
    public enum State { IDLE, GATHERING, UNPOWERED, CLAMP, READY, PAUSED, BLOCKED }

    private static final String KEY = "status.veilmatics.bander.";

    private ItemStack bed = ItemStack.EMPTY;
    private Item sample = Items.AIR;
    private int lot = DEFAULT;
    private @Nullable Direction waterSide;
    private boolean clamped, result;
    private int credit;
    private State signal = State.IDLE;
    private long lastStroke = Long.MIN_VALUE;
    private long handedAt = -1;
    private @Nullable Direction collector;
    // Four horizontal mouths, one nibble per tick, newest at the low end.
    private int inlets;
    private long receivedAt;

    /// Public outline of the bed, independent of the actual inventory.
    public record Load(Item pallet, Item material, int quantity) {
        private static final Load EMPTY = new Load(Items.AIR, Items.AIR, 0);

        public boolean wrapped() { return pallet == ContentRegistry.PARCEL.get(); }

        private Load discharged() {
            return new Load(wrapped() ? material : ContentRegistry.PARCEL.get(), material, quantity);
        }
    }

    private Load displayed = Load.EMPTY, departure = Load.EMPTY;

    public BandingEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.BANDING_DRIVE.get(), pos, state);
    }

    boolean stowed(long now) {
        return !clamped && !result && bed.isEmpty() && credit == 0 && AssemblyRecovery.still(now, lastStroke, 10);
    }

    public State signal() { return signal; }
    public Item pallet() { return displayed.pallet(); }
    public Item material() { return displayed.material(); }
    public int quantity() { return displayed.quantity(); }
    public Load displayed() { return displayed; }
    public Load departure() { return departure; }
    public int lot() { return lot; }
    public Item sample() { return sample; }
    public long lastStroke() { return lastStroke; }
    public long handedAt() { return handedAt; }
    public boolean pickedUp(Direction face, long tick) { return collector == face && handedAt == tick; }
    public int incoming(long tick) {
        long age = tick - receivedAt;
        return age >= 0 && age < 4 ? (inlets << (4 * (int) age)) & 0xffff : 0;
    }

    public boolean clamped() { return clamped; }
    public boolean result() { return result; }
    public @Nullable Direction waterSide() { return waterSide; }

    private boolean connected(ServerLevel server) {
        return level == server && !isRemoved() && TransportBlockEntity.available(server, worldPosition)
                && TransportBlockEntity.present(server, worldPosition) == this && server.isAreaLoaded(worldPosition, 1);
    }

    private void wake(ServerLevel server, int after) {
        if (level == server && !isRemoved()) server.scheduleTick(worldPosition, getBlockState().getBlock(), after);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) wake(server, TICKS);
    }

    void nearby(ServerLevel server) { wake(server, TICKS); }

    private void publish(ServerLevel server, State next, boolean updateBed) {
        if (signal == next && !updateBed) return;
        signal = next;
        if (updateBed) server.blockEntityChanged(worldPosition);
        server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    private boolean loaded() {
        return ParcelItem.authorized(bed) || ParcelItem.loose(bed) && bed.getCount() == lot;
    }

    private boolean accepts(ItemStack goods) {
        if (result || clamped || goods.isEmpty()) return false;
        if (ParcelItem.authorized(goods)) {
            var ticket = ParcelItem.lot(goods);
            return bed.isEmpty() && ticket != null && (sample == Items.AIR || ticket.material().value() == sample);
        }
        if (!ParcelItem.loose(goods) || goods.getMaxStackSize() < lot || sample != Items.AIR && !goods.is(sample))
            return false;
        return bed.isEmpty() || bed.getCount() < lot && ItemStack.isSameItemSameComponents(bed, goods);
    }

    String inlet(ServerLevel server, ItemStack goods) {
        if (!connected(server)) return "unloaded";
        if (server.hasNeighborSignal(worldPosition)) return "rack_pause";
        if (result || clamped || loaded()) return "occupied";
        return goods.getCount() == 1 && accepts(goods) ? "ready" : "rejected";
    }

    boolean receive(ServerLevel server, ItemStack unit, @Nullable Direction belt) {
        if (!inlet(server, unit).equals("ready")) return false;
        if (bed.isEmpty()) {
            bed = unit.copy();
            inlets = 0;
        } else bed.grow(1);
        if (belt != null) {
            long now = server.getGameTime();
            inlets = incoming(now) | (1 << belt.get2DDataValue());
            receivedAt = now;
        }
        publish(server, State.GATHERING, true);
        wake(server, TICKS);
        return true;
    }

    String outlet(ServerLevel server, @Nullable Item filter) {
        if (!connected(server)) return "unavailable";
        if (server.hasNeighborSignal(worldPosition)) return "rack_pause";
        if (!result || bed.isEmpty()) return "machine";
        return filter == null || bed.is(filter) && (bed.getComponentsPatch().isEmpty() || ParcelItem.authorized(bed))
                ? "stock" : "filtered";
    }

    /// Several belts may take loose contents on one tick. Only the belt
    /// that emptied the bed carries its visible sample out of the jaw.
    ItemStack collect(ServerLevel server, @Nullable Item filter, Direction face) {
        if (!outlet(server, filter).equals("stock")) return ItemStack.EMPTY;
        ItemStack taken = bed.split(1);
        result = !bed.isEmpty();
        if (!result) {
            handedAt = server.getGameTime();
            collector = face;
        }
        publish(server, result ? State.READY : State.IDLE, true);
        if (!result) wake(server, TICKS);
        return taken;
    }

    void choose(ServerLevel server, ItemStack selected) {
        if (!connected(server) || !bed.isEmpty()) return;
        if (selected.isEmpty()) {
            if (sample == Items.AIR) lot = next(lot);
            sample = Items.AIR;
        } else {
            if (!ParcelItem.loose(selected)) return;
            sample = selected.getItem();
            lot = count(selected.getCount() == 1 ? Math.min(lot, selected.getMaxStackSize()) : selected.getCount());
        }
        publish(server, signal, true);
        wake(server, TICKS);
    }

    void reclaim(ServerLevel server, Player player) {
        if (!connected(server) || bed.isEmpty() || !player.getMainHandItem().isEmpty()) return;
        var withdrawn = bed;
        bed = ItemStack.EMPTY;
        result = clamped = false;
        inlets = 0;
        lastStroke = Long.MIN_VALUE;
        player.setItemInHand(InteractionHand.MAIN_HAND, withdrawn);
        publish(server, State.IDLE, true);
        wake(server, TICKS);
    }

    /// Prefer a complete lot. Loose parts left in the crate must not block
    /// a full coil of another material behind them, including across slots.
    private int firstLot(Container box) {
        if (!bed.isEmpty()) {
            for (int i = 0; i < box.getContainerSize(); i++) if (accepts(box.getItem(i))) return i;
            return -1;
        }
        for (int i = 0; i < box.getContainerSize(); i++) {
            ItemStack stack = box.getItem(i);
            if (!accepts(stack)) continue;
            if (stack.getCount() >= lot || stack.is(ContentRegistry.PARCEL.get())) return i;
            int missing = lot - stack.getCount();
            for (int k = i + 1; k < box.getContainerSize(); k++) {
                ItemStack more = box.getItem(k);
                if (!ItemStack.isSameItemSameComponents(stack, more)) continue;
                missing -= more.getCount();
                if (missing <= 0) return i;
            }
        }
        return -1;
    }

    private boolean load(ServerLevel server, BlockPos port, Container box) {
        int first = firstLot(box);
        if (first < 0 || !ComparatorOutput.canMarkChanged(server, port, box)) return false;
        int needed = box.getItem(first).is(ContentRegistry.PARCEL.get()) ? 1 : lot - bed.getCount();
        for (int i = first; i < box.getContainerSize() && needed > 0; i++) {
            var entry = box.getItem(i);
            if (!accepts(entry)) continue;
            var incoming = box.removeItem(i, needed);
            if (incoming.isEmpty()) continue;
            needed -= incoming.getCount();
            if (bed.isEmpty()) bed = incoming;
            else bed.grow(incoming.getCount());
        }
        box.setChanged();
        return true;
    }

    private boolean unload(ServerLevel server, BlockPos port, Container box) {
        int slot = -1;
        for (int i = 0; i < box.getContainerSize(); i++) {
            var existing = box.getItem(i);
            if (!box.canPlaceItem(i, bed)) continue;
            if (existing.isEmpty()) {
                if (slot < 0) slot = i;
            } else if (ItemStack.isSameItemSameComponents(bed, existing)
                    && existing.getCount() < box.getMaxStackSize(existing)) {
                slot = i;
                break;
            }
        }
        if (slot < 0 || !ComparatorOutput.canSetItem(server, port, box, slot)) return false;
        int current = box.getItem(slot).getCount();
        int amount = Math.min(bed.getCount(), box.getMaxStackSize(bed) - current);
        if (amount <= 0) return false;
        var replacement = bed.copyWithCount(current + amount);
        bed.shrink(amount);
        result = !bed.isEmpty();
        if (!result) {
            handedAt = server.getGameTime();
            collector = null;
        }
        box.setItem(slot, replacement);
        box.setChanged();
        return true;
    }

    private boolean drawPower(ServerLevel server) {
        int paid = PowerCableBlock.transfer(server, worldPosition, null, STEP_J - credit, STEP_J, true);
        if (paid <= 0) return false;
        credit += paid;
        server.blockEntityChanged(worldPosition);
        if (credit < STEP_J) return false;
        credit = 0;
        return true;
    }

    private void closeCycle(ServerLevel server) {
        var ticket = ParcelItem.lot(bed);
        var replacement = ticket == null ? ParcelItem.seal(bed) : ticket.open();
        if (replacement.isEmpty()) return;
        bed = replacement;
        result = true;
        clamped = false;
        var port = worldPosition.relative(getBlockState().getValue(BandingBlock.FACING));
        var box = TransportBlockEntity.storage(server, TransportBlockEntity.present(server, port));
        boolean shipped = box != null && unload(server, port, box);
        publish(server, delivery(box, shipped), true);
    }

    /// A parcel waiting for belt pickup is not proof of a jam. Only an
    /// attached store that refused the actual transfer lights the stop.
    private State delivery(@Nullable Container target, boolean shipped) {
        if (!result) return State.IDLE;
        return target != null && !shipped ? State.BLOCKED : State.READY;
    }

    /// Stop scheduling empty machines unless an actual supply crate is attached.
    /// A belt deposit, a new neighbour or a settings change will wake the press.
    void step(ServerLevel server) {
        if (!connected(server)) {
            wake(server, 40);
            return;
        }
        if (server.hasNeighborSignal(worldPosition)) {
            publish(server, State.PAUSED, false);
            return;
        }
        Direction front = getBlockState().getValue(BandingBlock.FACING);
        if (result) {
            var port = worldPosition.relative(front);
            var box = TransportBlockEntity.storage(server, TransportBlockEntity.present(server, port));
            boolean shipped = box != null && unload(server, port, box);
            publish(server, delivery(box, shipped), shipped);
            if (!result || box != null) wake(server, TICKS);
            return;
        }
        boolean supplied = false;
        if (!loaded()) {
            var port = worldPosition.relative(front.getOpposite());
            var box = TransportBlockEntity.storage(server, TransportBlockEntity.present(server, port));
            supplied = box != null && load(server, port, box);
            if (!loaded()) {
                publish(server, bed.isEmpty() ? State.IDLE : State.GATHERING, supplied);
                if (box != null) wake(server, 20);
                return;
            }
        }
        var shaft = WaterShaft.find(server, worldPosition);
        if (shaft == null && !drawPower(server)) {
            publish(server, State.UNPOWERED, supplied);
            wake(server, TICKS);
            return;
        }
        waterSide = shaft;
        lastStroke = server.getGameTime();
        if (clamped) closeCycle(server);
        else {
            clamped = true;
            publish(server, State.CLAMP, true);
        }
        wake(server, TICKS);
    }

    Component read(ServerLevel server) {
        if (server.hasNeighborSignal(worldPosition)) return Component.translatable(KEY + "paused");
        if (bed.isEmpty()) return sample == Items.AIR
                ? Component.translatable(KEY + "batch", lot)
                : Component.translatable(KEY + "sample", sample.getDefaultInstance().getHoverName(), lot);
        if (result) return Component.translatable(KEY + "ready", bed.getHoverName(), bed.getCount());
        if (!loaded()) return Component.translatable(KEY + "gather", bed.getHoverName(), bed.getCount(), lot);
        boolean sealed = ParcelItem.authorized(bed);
        return Component.translatable(KEY + (signal == State.UNPOWERED ? "power" : sealed ? "opening" : "sealing"),
                bed.getHoverName(), bed.getCount());
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server) {
            var stock = bed;
            bed = ItemStack.EMPTY;
            if (!stock.isEmpty()) Block.popResource(server, pos, stock);
        }
        super.preRemoveSideEffects(pos, state);
    }

    boolean installJaw(Item kind, int quantity) {
        if (count(quantity) != quantity || !bed.isEmpty()) return false;
        if (kind != Items.AIR && (!ParcelItem.permitted(kind)
                || kind.getDefaultInstance().getMaxStackSize() < quantity)) return false;
        sample = kind;
        lot = quantity;
        return true;
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("bed", ItemStack.OPTIONAL_CODEC, bed);
        output.putInt("lot", lot);
        output.putInt("credit", credit);
        output.putBoolean("clamped", clamped);
        output.putBoolean("result", result);
        if (sample != Items.AIR) output.store("sample", Identifier.CODEC, BuiltInRegistries.ITEM.getKey(sample));
    }

    private static Item readItem(ValueInput input, String key) {
        return input.read(key, Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        lot = count(input.getIntOr("lot", DEFAULT));
        sample = readItem(input, "sample");
        if (!ParcelItem.permitted(sample)) sample = Items.AIR;
        boolean held = clamped, waiting = result;
        clamped = input.getBooleanOr("clamped", false);
        result = input.getBooleanOr("result", false);
        if (input.getBooleanOr("display", false)) {
            waterSide = WaterShaft.read(input);
            var item = readItem(input, "pallet");
            long moved = input.getLongOr("moved", Long.MIN_VALUE);
            long sent = input.getLongOr("handoff", -1);
            int face = input.getByteOr("collector", (byte) -1);
            collector = face >= 0 && face < 6 ? Direction.from3DDataValue(face) : null;
            // Only an attached store needs a final slide. A collecting belt
            // already draws the real item, even on the very tick of release.
            if (sent != handedAt || moved != lastStroke) {
                departure = Load.EMPTY;
                if (sent > handedAt && collector == null && displayed.material() != Items.AIR) {
                    if (waiting) departure = displayed;
                    else if (held && sent == moved) departure = displayed.discharged();
                }
            }
            handedAt = sent;
            inlets = input.getIntOr("inlets", 0);
            receivedAt = input.getLongOr("received", 0);
            displayed = item == Items.AIR ? Load.EMPTY : new Load(item, readItem(input, "material"),
                    Math.clamp(input.getIntOr("quantity", 0), 0, 64));
            lastStroke = moved;
            signal = State.values()[Math.clamp(input.getIntOr("phase", 0), 0, State.values().length - 1)];
            return;
        }
        bed = input.read("bed", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        credit = Math.clamp(input.getIntOr("credit", 0), 0, STEP_J - 1);
        if (bed.isEmpty()) result = false;
        if (result || !loaded()) clamped = false;
        signal = result ? State.READY : State.IDLE;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putBoolean("display", true);
        WaterShaft.write(tag, waterSide);
        tag.putInt("lot", lot);
        tag.putBoolean("clamped", clamped);
        tag.putBoolean("result", result);
        tag.putLong("moved", lastStroke);
        if (handedAt >= 0 && level != null && level.getGameTime() - handedAt < TICKS) {
            tag.putLong("handoff", handedAt);
            if (collector != null) tag.putByte("collector", (byte) collector.get3DDataValue());
        }
        if (!result && !bed.isEmpty() && level != null && incoming(level.getGameTime()) != 0) {
            tag.putInt("inlets", inlets);
            tag.putLong("received", receivedAt);
        }
        tag.putInt("phase", signal.ordinal());
        if (sample != Items.AIR) tag.putString("sample", BuiltInRegistries.ITEM.getKey(sample).toString());
        if (!bed.isEmpty()) {
            var ticket = ParcelItem.lot(bed);
            var label = ticket == null ? bed.getItem() : ticket.material().value();
            tag.putString("pallet", BuiltInRegistries.ITEM.getKey(bed.getItem()).toString());
            tag.putString("material", BuiltInRegistries.ITEM.getKey(label).toString());
            tag.putInt("quantity", ticket == null ? bed.getCount() : ticket.count());
        }
        return tag;
    }
}
