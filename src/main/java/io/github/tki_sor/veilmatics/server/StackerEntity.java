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

import static io.github.tki_sor.veilmatics.simulation.StackerTiming.*;

/// One counterweighted car. Belts can fill the receiving tray while the forks
/// travel and drain a second tray at the foot. A floor is touched only once
/// the car arrives; breaking the column never duplicates its inventory.
public final class StackerEntity extends BlockEntity {
    public enum Operation { HOME, STORE, FETCH, LOWER, RETRACT }
    public enum Signal { IDLE, NO_RACK, EMPTY, FULL, UNPOWERED, PAUSED, MOVING, READY }
    private static final Direction[] SIDES = Direction.values();
    private static final String KEY = "status.veilmatics.stacker.";

    private ItemStack receiving = ItemStack.EMPTY;
    private ItemStack fork = ItemStack.EMPTY;
    private ItemStack shipping = ItemStack.EMPTY;
    private Operation job = Operation.HOME;
    private Signal signal = Signal.IDLE;
    private int floor, target, from;
    private int credit;
    private boolean putFirst = true;
    private int pickSize = LOT;
    private long movedAt = Long.MIN_VALUE;
    private Item sample = Items.AIR;
    private int sampleBand;
    private int batch = LOT;
    private Item ticket = Items.AIR;
    private int ticketBand;
    private long requestUntil = Long.MIN_VALUE;

    // Public silhouettes on the client. Never send custom components or the
    // contents of unopened floors (even to someone tracking the same chunk).
    private Item incoming = Items.AIR;
    private Item lifted = Items.AIR;
    private Item outgoing = Items.AIR;

    public StackerEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.STACKER_CARRIAGE.get(), pos, state);
    }

    boolean stowed(long now) {
        return job == Operation.HOME && floor == 0 && credit == 0 && requestUntil < now
                && receiving.isEmpty() && fork.isEmpty() && shipping.isEmpty()
                && AssemblyRecovery.still(now, movedAt, STEP_TICKS);
    }

    public int floor() { return floor; }
    public int from() { return from; }
    public long movedAt() { return movedAt; }
    public Signal signal() { return signal; }
    public Item incoming() { return incoming; }
    public Item lifted() { return lifted; }
    public Item outgoing() { return outgoing; }
    public Item sample() { return sample; }
    public int sampleBand() { return sampleBand; }
    public int batch() { return batch; }

    private boolean connected(ServerLevel server) {
        return level == server && !isRemoved() && TransportBlockEntity.available(server, worldPosition)
                && TransportBlockEntity.present(server, worldPosition) == this && server.isAreaLoaded(worldPosition, 1);
    }

    private @Nullable PalletRackEntity rack(ServerLevel server, int n) {
        BlockPos pos = worldPosition.above(n);
        return server.isInWorldBounds(pos)
                && TransportBlockEntity.present(server, pos) instanceof PalletRackEntity bay
                && bay.getBlockState().getValue(PalletFrameBlock.FACE) == getBlockState().getValue(PalletFrameBlock.FACE)
                ? bay : null;
    }

    private int tiers(ServerLevel server) {
        int i = 0;
        while (i < FLOORS && rack(server, i + 1) != null) i++;
        return i;
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && (job != Operation.HOME || !receiving.isEmpty() || !fork.isEmpty()))
            wake(server, 1);
    }

    private void wake(ServerLevel server, int delay) {
        server.scheduleTick(worldPosition, getBlockState().getBlock(), delay);
    }

    private void changed(ServerLevel server, boolean visible) {
        server.blockEntityChanged(worldPosition);
        if (visible) server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    private void indicate(ServerLevel server, Signal next) {
        if (signal == next) return;
        signal = next;
        changed(server, true);
    }

    void sample(ServerLevel server, ItemStack item) {
        if (item.isEmpty() || !connected(server)) return;
        var band = ParcelItem.manifest(item);
        if (band != null) setOrder(server, band.material().value(), 1, band.count());
        else if (item.getComponentsPatch().isEmpty() && !item.is(ContentRegistry.PARCEL.get()))
            setOrder(server, item.getItem(), Math.clamp(item.getCount(), 1, LOT), 0);
    }

    void resetSample(ServerLevel server) {
        if (connected(server)) setOrder(server, Items.AIR, LOT, 0);
    }

    private void setOrder(ServerLevel server, Item kind, int count, int band) {
        if (kind == sample && count == batch && band == sampleBand) return;
        sample = kind;
        sampleBand = band;
        batch = count;
        // A pick already on the rails honours its ticket, not the new order.
        requestUntil = Long.MIN_VALUE;
        changed(server, true);
    }

    void reclaim(ServerLevel server, Player player) {
        if (!player.getMainHandItem().isEmpty() || !connected(server)) return;
        ItemStack crate;
        if (!shipping.isEmpty()) {
            crate = shipping;
            shipping = ItemStack.EMPTY;
        } else if ((job == Operation.HOME || job == Operation.STORE && floor == 0) && !fork.isEmpty()) {
            job = Operation.HOME;
            target = 0;
            crate = fork;
            fork = ItemStack.EMPTY;
        } else if (!receiving.isEmpty()) {
            crate = receiving;
            receiving = ItemStack.EMPTY;
        } else return;
        player.setItemInHand(InteractionHand.MAIN_HAND, crate);
        changed(server, true);
        wake(server, 1);
    }

    /// Check the admission plates before taking custody. This is independent
    /// of the 54-slot search and lets a blocked belt keep offering other routes.
    private boolean hasReceivingFloor(ServerLevel server, ItemStack goods) {
        for (int i = 1; i <= FLOORS; i++) {
            PalletRackEntity bay = rack(server, i);
            if (bay == null) return false;
            if (bay.canPlaceItem(0, goods)) return true;
        }
        return false;
    }

    String inlet(ServerLevel server, ItemStack goods) {
        if (!connected(server)) return "unloaded";
        if (server.hasNeighborSignal(worldPosition)) return "rack_pause";
        if (rack(server, 1) == null) return "rack_missing";
        if (goods.getCount() != 1 || !hasReceivingFloor(server, goods)) return "rejected";
        if (!receiving.isEmpty() && !ItemStack.isSameItemSameComponents(receiving, goods)) return "occupied";
        return receiving.getCount() < Math.min(LOT, goods.getMaxStackSize()) ? "ready" : "occupied";
    }

    boolean receive(ServerLevel server, ItemStack unit) {
        if (!inlet(server, unit).equals("ready")) return false;
        boolean first = receiving.isEmpty();
        if (first) receiving = unit.copy();
        else receiving.grow(1);
        changed(server, first);
        wake(server, STEP_TICKS);
        return true;
    }

    String outlet(ServerLevel server, @Nullable Item filter) {
        if (!connected(server)) return "unavailable";
        if (server.hasNeighborSignal(worldPosition)) return "rack_pause";
        if (!shipping.isEmpty()) return fits(shipping, filter) ? "stock" : "filtered";
        if (rack(server, 1) == null) return "rack_missing";
        return filter != null && (sampleBand != 0 || sample != Items.AIR && filter != sample) ? "filtered" : "machine";
    }

    private static boolean fits(ItemStack stack, @Nullable Item filter) {
        return filter == null || stack.is(filter) && stack.getComponentsPatch().isEmpty();
    }

    /// Empty belts request a pick. They never read inventory in the upper floors.
    /// A later request cannot retarget a car part-way up the rails.
    ItemStack collect(ServerLevel server, @Nullable Item filter) {
        var state = outlet(server, filter);
        if (state.equals("stock")) {
            var one = shipping.split(1);
            changed(server, shipping.isEmpty());
            if (shipping.isEmpty()) wake(server, 1);
            return one;
        }
        if (state.equals("machine") && job != Operation.FETCH && job != Operation.LOWER) {
            long now = server.getGameTime();
            Item wanted = filter != null ? filter : sample;
            if (requestUntil < now || ticket == wanted && ticketBand == sampleBand) {
                ticket = wanted;
                ticketBand = sampleBand;
                requestUntil = now + 40;
                wake(server, STEP_TICKS);
            }
        }
        return ItemStack.EMPTY;
    }

    private boolean requested(ServerLevel server) {
        return shipping.isEmpty() && requestUntil >= server.getGameTime();
    }

    private @Nullable Item wanted() { return ticket == Items.AIR ? null : ticket; }

    private void begin(ServerLevel server, int tiers) {
        var goods = !fork.isEmpty() ? fork : receiving;
        int place = 0, fetch = 0, nearest = 0, best = 0;
        boolean order = requested(server);
        if (goods.isEmpty() && !order) return;
        for (int i = 1; i <= tiers; i++) {
            PalletRackEntity tray = rack(server, i);
            if (tray == null) break;
            boolean collects = order && tray.pickSlot(wanted(), ticketBand) >= 0;
            if (collects && nearest == 0) nearest = fetch = i;
            if (goods.isEmpty()) {
                if (collects) break;
                continue;
            }
            // A signed bay gets first refusal. Among equivalent destinations,
            // pair two moves on one stroke, then prefer the shorter journey.
            int rank = (tray.tag() == Items.AIR ? 1 : 3) + (collects ? 1 : 0);
            if (rank > best && tray.freeSlot(goods) >= 0) {
                best = rank;
                place = i;
                fetch = collects ? i : nearest;
            }
            if (best == 4 || best == 3 && !order) break;
        }
        if (fetch != 0 && fetch != place && fork.isEmpty() && (!putFirst || place == 0)) {
            job = Operation.FETCH;
            target = fetch;
            putFirst = true;
            pickSize = batch;
            requestUntil = Long.MIN_VALUE;
        } else if (place != 0) {
            job = Operation.STORE;
            target = place;
            putFirst = false;
            if (fork.isEmpty()) {
                fork = receiving;
                receiving = ItemStack.EMPTY;
            }
        }
    }

    /// If a player opened, filled, locked or broke a floor, the old plan does
    /// not authorise a transfer. Keep the remaining cargo on the physical fork.
    private void dock(ServerLevel server, PalletRackEntity bay) {
        boolean fetch = job == Operation.FETCH;
        if (job == Operation.STORE) bay.unload(fork);
        if (!fork.isEmpty()) {
            job = Operation.RETRACT;
        } else {
            if (fetch || requested(server)) {
                int slot = bay.pickSlot(wanted(), ticketBand);
                if (slot >= 0) {
                    fork = bay.removeItem(slot, fetch ? pickSize : batch);
                    requestUntil = Long.MIN_VALUE;
                }
            }
            job = Operation.LOWER;
        }
        changed(server, true);
    }

    private void arrive(ServerLevel server) {
        if (job == Operation.LOWER && !fork.isEmpty() && shipping.isEmpty()) {
            shipping = fork;
            fork = ItemStack.EMPTY;
        }
        job = Operation.HOME;
        target = 0;
        changed(server, true);
    }

    private boolean drive(ServerLevel server) {
        // A real axle, wheel or elbow must touch the base. A partially paid
        // electrical step is retained if a working water shaft takes over.
        for (var dir : SIDES) {
            var state = PowerCableBlock.loaded(server, worldPosition.relative(dir));
            if (state == null || !state.is(ContentRegistry.SHAFT.get()) && !state.is(ContentRegistry.WATER_WHEEL.get())
                    && !state.is(ContentRegistry.SHAFT_ELBOW.get()) && !state.is(ContentRegistry.SHAFT_CLUTCH.get()))
                continue;
            if (MechanicalPressBlock.waterShaft(server, worldPosition, dir) == MechanicalPressBlock.Drive.RUNNING)
                return true;
        }
        int paid = PowerCableBlock.transfer(server, worldPosition, null, STEP_J - credit, STEP_J, true);
        if (paid > 0) {
            credit += paid;
            if (credit == STEP_J) {
                credit = 0;
                return true;
            }
            changed(server, false);
        }
        return false;
    }

    void step(ServerLevel server) {
        if (!connected(server)) {
            if (!isRemoved() && level == server) wake(server, 20);
            return;
        }
        long now = server.getGameTime();
        if (movedAt != Long.MIN_VALUE && now >= movedAt && now - movedAt < STEP_TICKS) {
            wake(server, (int) (STEP_TICKS - (now - movedAt)));
            return;
        }
        if (floor == 0 && (job == Operation.LOWER || job == Operation.RETRACT)) arrive(server);
        if (server.hasNeighborSignal(worldPosition)) {
            indicate(server, Signal.PAUSED);
            wake(server, STEP_TICKS);
            return;
        }
        int count = tiers(server);
        if (job == Operation.HOME) {
            begin(server, count);
            if (job == Operation.HOME) {
                boolean queued = !receiving.isEmpty() || !fork.isEmpty();
                indicate(server, !shipping.isEmpty() ? Signal.READY : count == 0 ? Signal.NO_RACK
                        : queued ? Signal.FULL : requested(server) ? Signal.EMPTY : Signal.IDLE);
                if (queued) wake(server, 20);
                return;
            }
            changed(server, true);
        }
        if (job == Operation.STORE || job == Operation.FETCH) {
            if (target > count) {
                // A missing tier is not a shortcut into a shelf floating above it.
                job = Operation.RETRACT;
                if (floor == 0) {
                    arrive(server);
                    wake(server, STEP_TICKS);
                    return;
                }
                changed(server, true);
            } else if (floor == target) {
                var bay = rack(server, floor);
                if (bay == null || !ComparatorOutput.canNotify(server, bay.getBlockPos())) {
                    wake(server, 20);
                    return;
                }
                dock(server, bay);
            }
        }
        if (drive(server)) {
            signal = Signal.MOVING;
            from = floor;
            floor += job == Operation.STORE || job == Operation.FETCH ? 1 : -1;
            movedAt = now;
            changed(server, true);
        } else indicate(server, Signal.UNPOWERED);
        wake(server, STEP_TICKS);
    }

    Component read(ServerLevel server) {
        if (!connected(server)) return Component.translatable("status.veilmatics.power_probe.unloaded");
        int count = tiers(server);
        var note = sample == Items.AIR ? Component.translatable(KEY + "any")
                : ParcelItem.description(sample, sampleBand);
        var phase = server.hasNeighborSignal(worldPosition) ? Signal.PAUSED
                : count == 0 && job == Operation.HOME ? Signal.NO_RACK : signal;
        var status = switch (phase) {
            case PAUSED -> Component.translatable(KEY + "paused");
            case NO_RACK -> Component.translatable(KEY + "missing");
            case UNPOWERED -> Component.translatable(KEY + "unpowered", credit, STEP_J);
            case MOVING -> Component.translatable(KEY + (job == Operation.STORE ? "storing"
                    : job == Operation.FETCH ? "fetching" : "lowering"), floor);
            case EMPTY -> Component.translatable(KEY + "empty");
            case FULL -> Component.translatable(KEY + "full");
            case READY -> Component.translatable(KEY + "ready", shipping.getCount());
            case IDLE -> Component.translatable(KEY + "idle");
        };
        return Component.translatable(KEY + "read", count, count * PalletRackEntity.SLOTS, note, batch, status);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server) {
            var goods = receiving;
            var inTransit = fork;
            var dispatch = shipping;
            receiving = fork = shipping = ItemStack.EMPTY;
            if (!goods.isEmpty()) Block.popResource(server, pos, goods);
            if (!inTransit.isEmpty()) Block.popResource(server, pos, inTransit);
            if (!dispatch.isEmpty()) Block.popResource(server, pos, dispatch);
        }
        super.preRemoveSideEffects(pos, state);
    }

    boolean installRequest(Item kind, int amount, int band) {
        if (amount < 1 || amount > LOT || band != 0 && (band < 2 || band > 64
                || amount != 1 || !ParcelItem.permitted(kind) || band > kind.getDefaultInstance().getMaxStackSize()))
            return false;
        sample = kind;
        sampleBand = band;
        batch = amount;
        return true;
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("receiving", ItemStack.OPTIONAL_CODEC, receiving);
        output.store("fork", ItemStack.OPTIONAL_CODEC, fork);
        output.store("shipping", ItemStack.OPTIONAL_CODEC, shipping);
        output.putInt("job", job.ordinal());
        output.putInt("floor", floor);
        output.putInt("target", target);
        output.putInt("credit", credit);
        output.putInt("lot", batch);
        output.putInt("ticket_size", pickSize);
        output.putBoolean("put_first", putFirst);
        output.putLong("moved", movedAt);
        if (sample != Items.AIR) output.store("sample", Identifier.CODEC, BuiltInRegistries.ITEM.getKey(sample));
        if (sampleBand != 0) output.putInt("sample_band", sampleBand);
        if (job == Operation.FETCH && ticket != Items.AIR) {
            output.store("ticket", Identifier.CODEC, BuiltInRegistries.ITEM.getKey(ticket));
            if (ticketBand != 0) output.putInt("ticket_band", ticketBand);
        }
    }

    private static Item readItem(ValueInput input, String key) {
        return input.read(key, Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        floor = Math.clamp(input.getIntOr("floor", 0), 0, FLOORS);
        batch = Math.clamp(input.getIntOr("lot", LOT), 1, LOT);
        sample = readItem(input, "sample");
        sampleBand = input.getIntOr("sample_band", 0);
        movedAt = input.getLongOr("moved", Long.MIN_VALUE);
        if (input.getBooleanOr("display", false)) {
            from = Math.clamp(input.getIntOr("from", floor), 0, FLOORS);
            signal = Signal.values()[Math.clamp(input.getIntOr("phase", 0), 0, Signal.values().length - 1)];
            incoming = readItem(input, "incoming");
            lifted = readItem(input, "lifted");
            outgoing = readItem(input, "outgoing");
            return;
        }
        receiving = input.read("receiving", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        shipping = input.read("shipping", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        fork = input.read("fork", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        job = Operation.values()[Math.clamp(input.getIntOr("job", 0), 0, Operation.values().length - 1)];
        credit = Math.clamp(input.getIntOr("credit", 0), 0, STEP_J - 1);
        target = Math.clamp(input.getIntOr("target", 0), 0, FLOORS);
        putFirst = input.getBooleanOr("put_first", true);
        ticket = readItem(input, "ticket");
        ticketBand = input.getIntOr("ticket_band", 0);
        pickSize = Math.clamp(input.getIntOr("ticket_size", LOT), 1, LOT);
        requestUntil = Long.MIN_VALUE;
        from = floor;
        if (job == Operation.STORE || job == Operation.FETCH) {
            if (target < floor || target == 0 || job == Operation.FETCH && !fork.isEmpty())
                job = Operation.RETRACT;
        }
        if (job == Operation.HOME && floor > 0) job = Operation.RETRACT;
        signal = shipping.isEmpty() ? Signal.IDLE : Signal.READY;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putBoolean("display", true);
        tag.putInt("from", from);
        tag.putInt("floor", floor);
        tag.putInt("phase", signal.ordinal());
        tag.putLong("moved", movedAt);
        tag.putInt("lot", batch);
        if (sample != Items.AIR) tag.putString("sample", BuiltInRegistries.ITEM.getKey(sample).toString());
        if (sampleBand != 0) tag.putInt("sample_band", sampleBand);
        if (!receiving.isEmpty()) tag.putString("incoming", BuiltInRegistries.ITEM.getKey(receiving.getItem()).toString());
        if (!fork.isEmpty()) tag.putString("lifted", BuiltInRegistries.ITEM.getKey(fork.getItem()).toString());
        if (!shipping.isEmpty()) tag.putString("outgoing", BuiltInRegistries.ITEM.getKey(shipping.getItem()).toString());
        return tag;
    }
}
