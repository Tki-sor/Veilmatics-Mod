package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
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

/// The roller stores motor work, never cargo. Even half-way through closing
/// a case, the stock is still real, accessible stock in the adjacent bays.
public final class CaseRollerEntity extends BlockEntity {
    public static final int LOT = DispatchTableEntity.LOT;
    public static final int INTERVAL = DispatchTableEntity.INTERVAL;
    public static final int STEP_J = DispatchTableEntity.STEP_J;
    private static final int LIMIT_J = strokes(SiteCaseItem.LIMIT) * STEP_J;
    public static int strokes(int units) { return Math.ceilDiv(units, LOT); }
    private static final String KEY = "status.veilmatics.roller.";

    public enum Phase { FEED, BAY, RETURN, EMPTY, LOADED, JAM, SLIP, PAUSED, POWER, RUN, SENT, IDLE }
    public enum Job { SEAL, OPEN, RETURN }
    private static final Direction[] SIDES = Direction.values();
    private Phase phase = Phase.FEED;
    private Direction origin = Direction.SOUTH, port = Direction.NORTH, hand = Direction.WEST;
    private Job job = Job.SEAL;
    private @Nullable Component shortage;
    private int credit, price, units, cursor;
    private Item sample = Items.AIR;
    private long at = Long.MIN_VALUE, retry;
    private boolean busy;

    public CaseRollerEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.ROLLER_DRUM.get(), pos, state);
    }

    boolean stowed(long now) {
        return !busy && credit == 0 && AssemblyRecovery.still(now, at, INTERVAL);
    }

    public Phase phase() { return phase; }
    public Job job() { return job; }
    public int units() { return units; }
    public Item sample() { return sample; }
    public Direction origin() { return origin; }
    public Direction outlet() { return port; }
    public Direction loosePort() { return hand; }
    public @Nullable Direction stoppedAt() {
        return switch (phase) {
            case JAM -> job == Job.OPEN ? hand : port;
            case RETURN -> port;
            default -> null;
        };
    }

    /// Only a refused shipment goes stale when its bay moves. Leave any
    /// paid movement, retained charge and the next dispatch time alone.
    boolean releaseStop(MachinePorts next) {
        if (stoppedAt() == null || origin == next.side(Role.FEED)
                && hand == next.side(Role.REAGENT) && port == next.side(Role.PRODUCT)) return false;
        phase = Phase.IDLE;
        return true;
    }

    public long movedAt() { return at; }
    public int output() {
        if (phase == Phase.SENT) return 15;
        if (price == 0 || credit == 0) return 0;
        return Math.clamp(15 * credit / price, 1, 14);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) wake(server, 2);
    }

    void wake(ServerLevel server, int delay) {
        if (!busy && !isRemoved()) server.scheduleTick(worldPosition, getBlockState().getBlock(), delay);
    }

    private boolean connected(ServerLevel server) {
        return level == server && !isRemoved() && TransportBlockEntity.present(server, worldPosition) == this;
    }

    // Only retained within one synchronous step. A page is quoted again
    // after the power network has finished sending any block updates.
    private record Stroke(Job job, Item sample, int units, int slot, Runnable deliver) {
        int cost() { return strokes(units) * STEP_J; }
    }

    private @Nullable Stroke seal(ServerLevel server, Container source, Container exit, DispatchTableEntity desk) {
        int length = source.getContainerSize();
        int slot = -1;
        for (int i = 0; i < length; i++) {
            int index = (i + cursor) % length;
            var stack = source.getItem(index);
            if (SiteCaseItem.units(stack) == 1 && SiteCaseItem.filled(stack) == 0) {
                slot = index;
                break;
            }
        }
        if (slot < 0) {
            phase = Phase.EMPTY;
            return null;
        }
        var offer = desk.offer(server, null);
        if (offer instanceof DispatchTableEntity.Pending hold) {
            shortage = hold.reason();
            phase = Phase.SLIP;
            return null;
        }
        var page = (DispatchTableEntity.Page) offer;
        var box = source.getItem(slot);
        var packed = box.copy();
        packed.set(ContentRegistry.CASE_PARTS.get(), page.load());
        int target = exit == source ? slot : FreightBay.landing(exit, packed);
        if (target < 0 || !exit.canPlaceItem(target, packed)) {
            phase = Phase.JAM;
            return null;
        }
        return new Stroke(Job.SEAL, page.load().stock().rows().getFirst().item(), page.load().size(), slot,
                () -> desk.seal(server, page, () -> {
                    box.shrink(1);
                    exit.setItem(target, packed);
                    if (source != exit) source.setChanged();
                }));
    }

    private static void land(Container end, int slot, ItemStack parts) {
        var present = end.getItem(slot);
        if (present.isEmpty()) end.setItem(slot, parts);
        else {
            present.grow(parts.getCount());
            end.setChanged();
        }
    }

    // Let another row through even if the first type is backed up. Return
    // the empty case separately so a blocked return cannot destroy a box.
    private @Nullable Stroke unpack(Container source, Container loose, @Nullable Container exit) {
        int length = source.getContainerSize();
        boolean loaded = false, empties = false;
        for (int i = 0; i < length; i++) {
            int slot = (i + cursor) % length;
            var box = source.getItem(slot);
            if (SiteCaseItem.units(box) == 0) continue;
            var rows = SiteCaseItem.rows(box);
            if (rows.isEmpty()) {
                if (source == exit) continue;
                empties = true;
                if (exit == null) continue;
                int landing = FreightBay.landing(exit, box);
                if (landing < 0) continue;
                return new Stroke(Job.RETURN, Items.AIR, 1, slot, () -> {
                    var empty = box.split(1);
                    exit.setItem(landing, empty);
                    source.setChanged();
                });
            }
            loaded = true;
            for (var row : rows) {
                var item = row.item();
                int count = Math.min(Math.min(LOT, row.target()), FreightBay.capacity(loose, item.getDefaultInstance()));
                if (count <= 0) continue;
                var goods = new ItemStack(item, count);
                int landing = FreightBay.landing(loose, goods);
                if (landing < 0) continue;
                return new Stroke(Job.OPEN, item, count, slot, () -> {
                    SiteCaseItem.adjust(box, item, -count);
                    land(loose, landing, goods);
                    if (loose != source) source.setChanged();
                });
            }
        }
        phase = loaded ? Phase.JAM : empties ? Phase.RETURN : Phase.LOADED;
        return null;
    }

    private @Nullable Stroke inspect(ServerLevel level, MachinePorts ports) {
        // The existing display packet carries all three sides. Record them
        // on a refused transfer too, not only after a successful shipment.
        origin = ports.side(Role.FEED);
        port = ports.side(Role.PRODUCT);
        hand = ports.side(Role.REAGENT);
        shortage = null;
        if (level.hasNeighborSignal(worldPosition)) {
            phase = Phase.PAUSED;
            return null;
        }
        var side = worldPosition.relative(ports.side(Role.REAGENT));
        var desk = TransportBlockEntity.present(level, side);
        job = desk instanceof DispatchTableEntity ? Job.SEAL : Job.OPEN;
        var source = FreightBay.find(level, worldPosition.relative(ports.side(Role.FEED)));
        if (source == null) {
            phase = Phase.FEED;
            return null;
        }
        var target = FreightBay.find(level, worldPosition.relative(ports.side(Role.PRODUCT)));
        if (desk instanceof DispatchTableEntity dispatch && FreightBay.online(level, side)) {
            if (target == null) {
                phase = Phase.RETURN;
                return null;
            }
            return seal(level, source, target, dispatch);
        }
        var loose = FreightBay.find(level, side);
        if (loose == null) {
            phase = Phase.BAY;
            return null;
        }
        return unpack(source, loose, target);
    }

    private void motor(ServerLevel server) {
        var ports = MachinePorts.resolve(server, worldPosition, getBlockState());
        var stroke = inspect(server, ports);
        if (stroke == null) {
            price = 0;
            return;
        }
        int due = stroke.cost() - credit;
        int paid = due <= 0 ? 0 : PowerCableBlock.transfer(server, worldPosition, ports.side(Role.POWER),
                Math.min(STEP_J, due), STEP_J, true);
        if (paid > 0) {
            credit += paid;
            if (!connected(server)) return;
            ports = MachinePorts.resolve(server, worldPosition, getBlockState());
            stroke = inspect(server, ports);
            if (stroke == null) {
                price = 0;
                return;
            }
        }
        job = stroke.job;
        price = stroke.cost();
        sample = stroke.sample;
        units = stroke.units;
        if (price > credit) {
            phase = paid > 0 ? Phase.RUN : Phase.POWER;
            return;
        }
        credit -= price;
        phase = Phase.SENT;
        at = server.getGameTime();
        cursor = stroke.slot + 1;
        stroke.deliver.run();
    }

    void step(ServerLevel server) {
        if (busy || !connected(server)) return;
        long now = server.getGameTime();
        if (now < retry) {
            wake(server, Math.clamp(retry - now, 1, INTERVAL));
            return;
        }
        int old = output(), energy = credit, quantity = units;
        var before = phase;
        var lastStop = stoppedAt();
        var kind = job;
        var goods = sample;
        busy = true;
        retry = now + INTERVAL;
        try {
            motor(server);
            if (!connected(server)) return;
            if (energy != credit || at == now) server.blockEntityChanged(worldPosition);
            if (phase != before || stoppedAt() != lastStop || job != kind || sample != goods
                    || units != quantity || old != output() || at == now) {
                var state = getBlockState();
                server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
                if (old != output()) ComparatorOutput.updateTransport(server, worldPosition, state.getBlock());
            }
        } finally {
            busy = false;
        }
        wake(server, phase == Phase.SENT || phase == Phase.RUN || phase == Phase.POWER ? INTERVAL : 24);
    }

    Component read() {
        if (phase == Phase.IDLE) return Component.translatable("factory.veilmatics.hold");
        if (phase == Phase.SLIP && shortage != null) return shortage;
        if (phase == Phase.SENT && job == Job.OPEN)
            return Component.translatable(KEY + "contents", sample.getDefaultInstance().getHoverName(), units);
        return Component.translatable(KEY + phase.name().toLowerCase(Locale.ROOT),
                Component.translatable(KEY + "job." + job.name().toLowerCase(Locale.ROOT)), units,
                EngineeringUnits.energy(credit), EngineeringUnits.energy(price));
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("reserve", credit);
        output.putInt("next", cursor);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        if (input.getBooleanOr("dial", false)) {
            job = Job.values()[Math.clamp(input.getIntOr("job", 0), 0, Job.values().length - 1)];
            phase = Phase.values()[Math.clamp(input.getIntOr("phase", 0), 0, Phase.values().length - 1)];
            sample = input.read("sample", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
            at = input.getLongOr("at", Long.MIN_VALUE);
            int faces = input.getIntOr("sides", 0);
            origin = SIDES[Math.min(faces & 7, 5)];
            port = SIDES[Math.min((faces >> 3) & 7, 5)];
            hand = SIDES[Math.min((faces >> 6) & 7, 5)];
            units = Math.clamp(input.getIntOr("units", 0), 0, SiteCaseItem.LIMIT);
            credit = input.getIntOr("level", 0);
            price = 15;
            return;
        }
        credit = Math.clamp(input.getIntOr("reserve", 0), 0, LIMIT_J);
        cursor = Math.clamp(input.getIntOr("next", 0), 0, 128);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putBoolean("dial", true);
        tag.putInt("job", job.ordinal());
        tag.putInt("phase", phase.ordinal());
        tag.putInt("level", output());
        tag.putInt("units", units);
        tag.putLong("at", at);
        tag.putInt("sides", origin.ordinal() | (port.ordinal() << 3) | (hand.ordinal() << 6));
        if (sample != Items.AIR) tag.putString("sample", BuiltInRegistries.ITEM.getKey(sample).toString());
        return tag;
    }
}
