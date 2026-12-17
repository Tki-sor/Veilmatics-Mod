package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.LinkedHashMap;
import java.util.Map;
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

/// A mechanical sight glass for a sample or a kit, not an inventory. Its periodic,
/// quantized display is never used to authorize a pickup.
public final class RestockGaugeEntity extends BlockEntity {
    private static final String KEY = "status.veilmatics.restock_gauge.";
    public static final int LIMIT = 64;
    private Item item = Items.AIR;
    private int goal = 1;
    private int settled;
    private int inbound;
    private int received, due;
    private boolean stopped;
    private boolean linked;

    private @Nullable RestockSet batch;
    private @Nullable RestockReceipt tally;
    public @Nullable RestockReceipt tally() { return tally; }
    @Nullable RestockSet batch() { return batch; }

    int floor(Item part) {
        return batch != null ? batch.floor(part) : part == item ? goal : 0;
    }

    void request(Map<Item, Integer> goals, Item filter) {
        if (batch != null) batch.merge(goals, filter);
        else if (filter == Items.AIR || filter == item) goals.merge(item, goal, Math::max);
    }

    public RestockGaugeEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.RESTOCK_GAUGE_ENTITY.get(), pos, state);
    }

    public Direction face() { return getBlockState().getValue(RestockGaugeBlock.FACING); }
    public Item item() { return item; }
    public int goal() { return goal; }
    public int signal() { return settled; }
    public int inbound() { return inbound; }
    public int received() { return received; }
    public int due() { return due; }
    public boolean stopped() { return stopped; }
    public boolean linked() { return linked; }

    static @Nullable RestockGaugeEntity at(ServerLevel level, BlockPos bay, Direction side) {
        var pos = bay.relative(side);
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null || !(state.getBlock() instanceof RestockGaugeBlock)
                || state.getValue(RestockGaugeBlock.FACING) != side.getOpposite()
                || !(TransportBlockEntity.present(level, pos) instanceof RestockGaugeEntity meter)
                || meter.getBlockState() != state || meter.isRemoved() || meter.item == Items.AIR) return null;
        return meter;
    }

    boolean active(ServerLevel server) {
        return FreightBay.online(server, worldPosition) && !server.hasNeighborSignal(worldPosition);
    }

    static int count(Container bin, Item sample) {
        int n = 0;
        for (int i = 0; i < bin.getContainerSize(); i++) {
            var stack = bin.getItem(i);
            if (stack.is(sample) && stack.isComponentsPatchEmpty()) n += stack.getCount();
        }
        return n;
    }

    void adjust(ServerLevel server, ItemStack hand, boolean clear) {
        if (clear) configure(server, Items.AIR, 1);
        else if (!hand.isEmpty()) configure(server, hand.getItem(), hand.getCount());
        else if (batch != null) {
            prime(batch.next());
            publish(server);
        } else if (item != Items.AIR) {
            int next = goal == LIMIT ? 1 : goal < 4 ? 4 : Integer.highestOneBit(goal) << 1;
            configure(server, item, next);
        }
    }

    void configure(ServerLevel level, Item sample, int amount) {
        prime(sample, amount);
        publish(level);
    }

    void prime(RestockSet sheet) {
        batch = sheet;
        tally = null;
        var first = sheet.bill().rows().getFirst();
        item = first.item();
        goal = first.target() * sheet.sets();
    }

    void prime(Item sample, int amount) {
        batch = null;
        tally = null;
        item = sample;
        goal = Math.clamp(amount, 1, LIMIT);
    }

    void publish(ServerLevel level) {
        setChanged();
        update(level, true);
    }

    private @Nullable Container bin(ServerLevel server) {
        var at = worldPosition.relative(face());
        var state = PowerCableBlock.loaded(server, at);
        return state != null && WorksCrateBlock.accepts(state) ? FreightBay.find(server, at) : null;
    }

    private int expected(ServerLevel level, int stocked) {
        if (stocked >= goal) return 0;
        var arrivals = new AssemblyArrivals(worldPosition.relative(face()));
        return arrivals.inspectBin(level) ? arrivals.waiting(item) : -1;
    }

    Component readout(ServerLevel server) {
        if (item == Items.AIR) return Component.translatable(KEY + "empty");
        var bay = bin(server);
        if (bay == null) return Component.translatable(KEY + "bin");
        if (batch != null && tally != null) {
            var line = tally.focus();
            if (tally.ready() == tally.sets())
                return Component.translatable(KEY + "complete", tally.sets(), tally.rows().size());
            var name = line.item().getDefaultInstance().getHoverName();
            return Component.translatable(KEY + (!active(server) ? "halt" : stopped ? "hold" : tally.tight() ? "tight" : "line"),
                    tally.ready(), tally.sets(), name, line.received(), line.target(), line.due());
        }
        int have = count(bay, item);
        var title = item.getDefaultInstance().getHoverName();
        if (!active(server)) return Component.translatable(KEY + "off", title, have, goal);
        int due = expected(server, have);
        if (due < 0) return Component.translatable(KEY + "route", title, have, goal);
        if (due > 0) return Component.translatable(KEY + "road", title, have, goal, due);
        return Component.translatable(KEY + "stock", title, have, goal);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && item != Items.AIR)
            server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    void sample(ServerLevel server) { update(server, false); }

    private void update(ServerLevel level, boolean force) {
        if (isRemoved()) return;
        var crate = item == Items.AIR ? null : bin(level);
        boolean connected = crate != null;
        int have, onRoad;
        if (batch == null) {
            have = connected ? count(crate, item) : 0;
            onRoad = connected ? expected(level, have) : 0;
        } else {
            var gaps = new LinkedHashMap<Item, Integer>();
            batch.merge(gaps, Items.AIR);
            boolean full = connected && RestockCall.deduct(crate, gaps);
            var road = connected && !full ? new AssemblyArrivals(worldPosition.relative(face())) : null;
            boolean scanned = full || road != null && road.inspectBin(level);
            var receipt = full && tally != null && tally.ready() == batch.sets()
                    ? tally : RestockReceipt.read(batch, gaps, crate, scanned ? road : null);
            force |= !receipt.equals(tally);
            tally = receipt;
            var row = receipt.focus();
            item = row.item();
            goal = row.target();
            have = row.received();
            onRoad = scanned ? row.due() : -1;
        }
        boolean brake = connected && (!active(level) || onRoad < 0);
        int actual = have == 0 ? 0 : Math.max(1, Math.min(have, goal) * 15 / goal);
        int transit = Math.clamp(Math.ceilDiv(Math.max(0, onRoad) * 15, goal), 0, 15 - actual);
        var shell = getBlockState();
        if (item != Items.AIR)
            level.scheduleTick(worldPosition, shell.getBlock(), 12 + Math.floorMod(worldPosition.hashCode(), 5));
        // Public order only, never expose the size of a surplus. Deliver a
        // clipped count in the existing low-rate display update; one gauge
        // step can contain several items on the larger settings.
        int here = Math.min(have, goal), moving = Math.clamp(onRoad, 0, goal - here);
        if (!force && linked == connected && stopped == brake && settled == actual && inbound == transit
                && here == received && moving == due) return;
        received = here;
        due = moving;
        boolean notify = settled != actual;
        linked = connected;
        stopped = brake;
        settled = actual;
        inbound = transit;
        level.sendBlockUpdated(worldPosition, shell, shell, Block.UPDATE_CLIENTS);
        if (notify && ComparatorOutput.canNotify(level, worldPosition))
            ComparatorOutput.update(level, worldPosition, shell.getBlock());
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        if (item != Items.AIR) tag.putString("part", BuiltInRegistries.ITEM.getKey(item).toString());
        tag.putInt("goal", goal);
        tag.putInt("signal", settled);
        tag.putInt("road", inbound);
        if (tally != null) tag.putIntArray("manifest", tally.pack());
        else tag.putShort("load", (short) (received | due << 7));
        tag.putBoolean("paused", stopped);
        tag.putBoolean("linked", linked);
        return tag;
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (batch != null) {
            out.store("stock_order", KitDocketItem.Bill.CODEC, batch.bill());
            out.putInt("sets", batch.sets());
            return;
        }
        if (item != Items.AIR) out.putString("part", BuiltInRegistries.ITEM.getKey(item).toString());
        out.putInt("goal", goal);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        item = in.read("part", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
        goal = Math.clamp(in.getIntOr("goal", 1), 1, LIMIT);
        settled = Math.clamp(in.getIntOr("signal", 0), 0, 15);
        inbound = Math.clamp(in.getIntOr("road", 0), 0, 15 - settled);
        int load = in.getShortOr("load", (short) 0);
        received = Math.min(load & 127, goal);
        due = Math.clamp(load >> 7, 0, goal - received);
        stopped = in.getBooleanOr("paused", false);
        linked = in.getBooleanOr("linked", false);
        batch = null;
        tally = in.getIntArray("manifest").map(RestockReceipt::unpack).orElse(null);
        var order = in.read("stock_order", KitDocketItem.Bill.CODEC).orElse(null);
        if (order != null) {
            var sheet = RestockSet.from(order, in.getIntOr("sets", 1));
            if (sheet != null) prime(sheet);
        } else if (tally != null) {
            var focus = tally.focus();
            item = focus.item();
            goal = focus.target();
            received = focus.received();
            due = focus.due();
        }
    }
}
