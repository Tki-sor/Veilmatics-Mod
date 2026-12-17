package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.DemandFeederEntity.Phase;
import io.github.tki_sor.veilmatics.server.DemandFeederEntity.Pull;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// Three physical stock faces behind one demand nose. A single request, made
/// by the nose when its first belt is free, drives the whole mechanism. No
/// network-wide inventory, always-ticking search, phantom slot or item pipe.
public final class StockCarouselEntity extends BlockEntity {
    public static final int SWEEP = PickerArmEntity.HALF, COST_J = 2 * PickerArmEntity.STROKE_J;
    public enum Stage { PARK, WAIT, MOTOR, SWING, RETURN, STALE, EMPTY, STOP }
    private static final String KEY = "status.veilmatics.stock_carousel.";
    private static final Pull MOVING = Pull.stopped(Phase.SWING), OBSTRUCTED = Pull.stopped(Phase.BRAKE);
    private ItemStack held = ItemStack.EMPTY;
    private Item mark = Items.AIR;
    private Stage stage = Stage.PARK;
    private int credit, port, next;
    private long start = -100, lastDraw = -100;
    private boolean busy;

    public StockCarouselEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.CAROUSEL_SPINDLE.get(), pos, state);
    }

    boolean stowed(long now) {
        return !busy && held.isEmpty() && credit == 0 && AssemblyRecovery.still(now, start, SWEEP);
    }

    public Stage stage() { return stage; }
    public long start() { return start; }
    public int port() { return port; }
    public Item mark() { return mark; }
    public int credit() { return credit; }
    int signal() { return held.isEmpty() ? 0 : stage == Stage.STALE ? 15 : 8; }

    private Direction front() { return getBlockState().getValue(StockCarouselBlock.FACING); }
    private BlockPos bay(int index) {
        var facing = front();
        return worldPosition.relative(switch (index) {
            case 0 -> facing.getCounterClockWise();
            case 1 -> facing.getOpposite();
            default -> facing.getClockWise();
        });
    }

    private boolean present(ServerLevel server) {
        return level == server && !isRemoved() && FreightBay.online(server, worldPosition)
                && TransportBlockEntity.present(server, worldPosition) == this;
    }

    private boolean linked(ServerLevel server, DemandFeederEntity head, Direction nose) {
        return present(server) && front() == nose && head.getBlockPos().equals(worldPosition.relative(nose))
                && !head.isRemoved() && head.getLevel() == server
                && TransportBlockEntity.present(server, head.getBlockPos()) == head
                && head.getBlockState().getValue(DemandFeederBlock.FACING) == nose;
    }

    /// A flattened offer keeps each slot's owner. A local reserve on the
    /// first shelf must not hide the same part on another shelf.
    private static final class Shelves extends CompoundContainer {
        private final Container first;
        private final Container second;

        private Shelves(Container first, Container second) {
            super(first, second);
            this.first = first;
            this.second = second;
        }
    }

    static Container owner(Container offer, int slot) {
        while (offer instanceof Shelves shelves) {
            if (slot >= shelves.first.getContainerSize()) return shelves.second;
            offer = shelves.first;
        }
        return offer;
    }

    /// The consumer ranks available stock in one pass. Flatten up to three
    /// loaded, unlocked stores for the quote only. Removal is always against
    /// the actual bay, so that its own comparator remains authoritative.
    private Pull collect(ServerLevel server, DemandFeederEntity head, TransportBlockEntity belt, Direction nose,
                         DemandFeederEntity.Order orderSource, List<ItemStack> trail, int depth) {
        Container combined = null;
        var stores = new Container[3];
        for (int n = 0; n < 3; n++) {
            int index = (next + n) % 3;
            var bay = FreightBay.find(server, bay(index));
            if (bay == null) continue;
            stores[index] = bay;
            combined = combined == null ? bay : new Shelves(combined, bay);
        }
        if (combined == null) {
            stage = Stage.EMPTY;
            return Pull.stopped(Phase.RACK);
        }
        Pull choice = orderSource.request(server, trail, depth, combined, 0);
        if (choice.slot() < 0) {
            stage = choice.phase() == Phase.SHORT ? Stage.WAIT : Stage.PARK;
            return choice;
        }

        int index = next;
        int slot = choice.slot();
        for (int n = 0; n < 3; n++) {
            var bay = stores[index];
            if (bay != null) {
                if (slot < bay.getContainerSize()) break;
                slot -= bay.getContainerSize();
            }
            index = (index + 1) % 3;
        }
        var source = stores[index];
        if (source == null || slot < 0 || slot >= source.getContainerSize()) return OBSTRUCTED;
        var pos = bay(index);
        var part = source.getItem(slot);
        if (!PickerRoute.matches(part, choice.sample()) || !ComparatorOutput.canSetItem(server, pos, source, slot)
                || !belt.receivePick(server, head.getBlockPos(), nose, part.copyWithCount(1), false))
            return Pull.stopped(Phase.CLOSED);

        if (credit < COST_J) {
            stage = Stage.MOTOR;
            long now = server.getGameTime();
            if (now >= lastDraw && now - lastDraw < SWEEP) return Pull.stopped(Phase.DRIVE);
            lastDraw = now;
            credit += PowerCableBlock.transfer(server, worldPosition, null, COST_J - credit, COST_J, true);
            if (credit < COST_J) return Pull.stopped(Phase.DRIVE);
            // Drawing may have notified another machine. Never rely on the
            // pre-draw item, selection or neighbouring block in that case.
            if (!linked(server, head, nose) || server.hasNeighborSignal(worldPosition)
                    || server.hasNeighborSignal(head.getBlockPos())) return Pull.stopped(Phase.HOLD);
            return collect(server, head, belt, nose, orderSource, trail, depth);
        }
        held = part.copyWithCount(1);
        part.shrink(1);
        port = index;
        next = (index + 1) % 3;
        credit -= COST_J;
        stage = Stage.SWING;
        start = server.getGameTime();
        source.setChanged();
        return MOVING;
    }

    private Pull offer(ServerLevel server, DemandFeederEntity head, TransportBlockEntity belt, Direction nose,
                       DemandFeederEntity.Order orderSource, List<ItemStack> trail, int depth) {
        long age = server.getGameTime() - start;
        if (age >= 0 && age < SWEEP) return MOVING;
        // A worker can hand-fill a pocket, change the belt or swap the die
        // while the part is in the clamp. Requote the real contents; the
        // return sweep never substitutes a different part or a different bin.
        if (stage == Stage.RETURN || stage == Stage.STALE) return returnPart(server);
        if (held.getCount() != 1 || !held.getComponentsPatch().isEmpty()) {
            stage = Stage.STALE;
            return OBSTRUCTED;
        }
        var order = orderSource.request(server, trail, depth, new SimpleContainer(held.copy()), 0);
        if (order.slot() < 0) {
            if (order.phase() == Phase.IDLE || order.phase() == Phase.STRAY) return order;
            stage = Stage.RETURN;
            start = server.getGameTime();
            return MOVING;
        }

        if (!belt.receivePick(server, head.getBlockPos(), nose, held, false)) return Pull.stopped(Phase.CLOSED);
        var cargo = held;
        held = ItemStack.EMPTY;
        if (!belt.receivePick(server, head.getBlockPos(), nose, cargo, true)) {
            if (!isRemoved()) held = cargo;
            else Block.popResource(server, worldPosition, cargo);
            return Pull.stopped(Phase.CLOSED);
        }
        stage = Stage.PARK;
        return order;
    }

    private Pull returnPart(ServerLevel server) {
        stage = Stage.STALE;
        var pos = bay(port);
        var source = FreightBay.find(server, pos);
        int slot = source == null ? -1 : FreightBay.landing(source, held);
        if (slot < 0 || !ComparatorOutput.canSetItem(server, pos, source, slot)) return OBSTRUCTED;
        var cargo = held;
        held = ItemStack.EMPTY;
        stage = Stage.PARK;
        source.setItem(slot, cargo.copyWithCount(cargo.getCount() + source.getItem(slot).getCount()));
        source.setChanged();
        return MOVING;
    }

    Pull dispatch(ServerLevel server, DemandFeederEntity head, TransportBlockEntity belt, Direction nose,
                  DemandFeederEntity.Order orderSource, List<ItemStack> trail, int depth) {
        if (busy || !linked(server, head, nose)) return Pull.stopped(Phase.RACK);
        busy = true;
        var before = stage;
        int old = signal(), oldCredit = credit;
        try {
            if (server.hasNeighborSignal(worldPosition)) {
                if (held.isEmpty()) stage = Stage.STOP;
                return Pull.stopped(Phase.HOLD);
            }
            return held.isEmpty() ? collect(server, head, belt, nose, orderSource, trail, depth)
                    : offer(server, head, belt, nose, orderSource, trail, depth);
        } finally {
            if (!isRemoved() && (before != stage || old != signal() || credit != oldCredit)) sync(server, old);
            busy = false;
        }
    }

    boolean takeBack(ServerLevel server, ServerPlayer viewer) {
        if (busy || held.isEmpty() || !present(server)) return false;
        int old = signal();
        var cargo = held;
        held = ItemStack.EMPTY;
        stage = Stage.PARK;
        sync(server, old);
        viewer.getInventory().placeItemBackInInventory(cargo, Prediction.SERVER_ONLY);
        return true;
    }

    private void sync(ServerLevel server, int old) {
        mark = held.isEmpty() ? Items.AIR : held.getItem();
        server.blockEntityChanged(worldPosition);
        var state = getBlockState();
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        if (old != signal()) ComparatorOutput.update(server, worldPosition, state.getBlock());
    }

    public Component read() {
        var status = Component.translatable(KEY + stage.name().toLowerCase(Locale.ROOT));
        if (mark != Items.AIR) status.append("  ·  ").append(mark.getDefaultInstance().getHoverName());
        if (stage == Stage.MOTOR) status.append("  " + EngineeringUnits.energy(credit) + " / " + EngineeringUnits.energy(COST_J));
        return status;
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server && !held.isEmpty()) {
            var cargo = held;
            held = ItemStack.EMPTY;
            Block.popResource(server, pos, cargo);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("port", port);
        out.putInt("next", next);
        out.putInt("power", credit);
        out.putLong("started", start);
        out.putLong("paid", lastDraw);
        out.putInt("stage", stage.ordinal());
        out.store("held", ItemStack.OPTIONAL_CODEC, held);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        port = Math.clamp(in.getIntOr("port", 0), 0, 2);
        next = Math.clamp(in.getIntOr("next", 0), 0, 2);
        credit = Math.clamp(in.getIntOr("power", 0), 0, COST_J);
        start = in.getLongOr("started", -100);
        lastDraw = in.getLongOr("paid", -100);
        stage = Stage.values()[Math.clamp(in.getIntOr("stage", 0), 0, Stage.values().length - 1)];
        if (in.getBooleanOr("display", false)) {
            mark = in.read("icon", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
            return;
        }
        held = in.read("held", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        mark = held.isEmpty() ? Items.AIR : held.getItem();
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var out = new CompoundTag();
        out.putBoolean("display", true);
        out.putInt("port", port);
        out.putInt("power", credit);
        out.putLong("started", start);
        out.putInt("stage", stage.ordinal());
        if (mark != Items.AIR) out.putString("icon", BuiltInRegistries.ITEM.getKey(mark).toString());
        return out;
    }
}
