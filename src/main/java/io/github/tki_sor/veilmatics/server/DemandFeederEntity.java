package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import java.util.ArrayList;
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
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// The toothed belt drives one pawl; the pawl withdraws only when the
/// belt can take that exact piece. No virtual pipe, cargo cache or remote
/// inventory edits. A changed route is retraced at the next open tooth.
public final class DemandFeederEntity extends BlockEntity {
    public static final int REACH = 16;
    public enum Phase { LINE, IDLE, HOLD, RACK, STRAY, SHORT, SENT, READY, BUSY, CLOSED, SWING, BRAKE, DRIVE }

    @FunctionalInterface
    interface Order {
        Pull request(ServerLevel level, List<ItemStack> traffic, int depth, Container stock, int cursor);
    }

    record Pull(Phase phase, int slot, Item sample, int pocket) {
        static final Pull IDLE = stopped(Phase.IDLE), STRAY = stopped(Phase.STRAY), READY = stopped(Phase.READY);

        static Pull stopped(Phase kind) { return new Pull(kind, -1, Items.AIR, -1); }
        static Pull pick(int slot, Item part, int pocket) { return new Pull(Phase.SENT, slot, part, pocket); }
        static Pull shortage(Item part, int pocket) { return new Pull(Phase.SHORT, -1, part, pocket); }
    }

    private static final String KEY = "status.veilmatics.demand_feeder.";
    private int cursor;
    private int pitch;
    private Phase phase = Phase.LINE;
    private Item part = Items.AIR;
    private int pocket = -1;
    private long stamped = -100;
    private int travel = 8;
    private boolean busy;
    // The regulation dial means different things on the two kinds of line.
    // Reuse the routing pass; labels must not walk the conveyor every frame.
    private boolean supplyingLab;

    public DemandFeederEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.DEMAND_SHUTTLE.get(), pos, state);
    }

    boolean stowed(long now) {
        return !busy && AssemblyRecovery.still(now, stamped, travel);
    }

    public Phase phase() { return phase; }
    public int pitch() { return pitch; }
    public boolean sampleLine() { return supplyingLab; }

    public Component target() {
        String key = phase == Phase.LINE ? "feed_window" : supplyingLab ? "feed_samples" : "feed_sets";
        return Component.translatable("factory.veilmatics." + key, 1 << pitch);
    }
    public Item part() { return part; }
    public int pocket() { return pocket; }
    public long stamped() { return stamped; }
    public int travel() { return travel; }
    int signal() { return phase == Phase.SHORT ? 15 : 0; }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) wake(server, 2);
    }

    void wake(ServerLevel server, int ticks) {
        if (!busy && !isRemoved()) server.scheduleTick(worldPosition, getBlockState().getBlock(), ticks);
    }

    void index(ServerLevel server, boolean back) {
        if (busy) return;
        pitch = (pitch + (back ? 3 : 1)) & 3;
        publish(server);
        wake(server, 1);
    }

    void step(ServerLevel server) {
        if (busy || isRemoved() || level != server || TransportBlockEntity.present(server, worldPosition) != this) return;
        if (!FreightBay.online(server, worldPosition)) {
            wake(server, 20);
            return;
        }
        long elapsed = server.getGameTime() - stamped;
        if (elapsed >= 0 && elapsed < travel) {
            wake(server, (int)(travel - elapsed));
            return;
        }
        busy = true;
        try {
            int old = signal();
            boolean wasSamples = supplyingLab;
            var request = server.hasNeighborSignal(worldPosition) ? Pull.stopped(Phase.HOLD) : inspect(server);
            if (isRemoved()) return;
            if (request.phase() == Phase.LINE) supplyingLab = false;
            if (wasSamples != supplyingLab || phase != request.phase() || pocket != request.pocket() || part != request.sample()
                    || request.phase() == Phase.SENT) {
                phase = request.phase();
                pocket = request.pocket();
                part = request.sample();
                publish(server);
                if (old != signal()) ComparatorOutput.update(server, worldPosition, getBlockState().getBlock());
            }
        } finally {
            busy = false;
        }
        wake(server, switch (phase) {
            case SENT -> travel;
            case BUSY, SWING -> 2;
            case READY -> 4;
            case SHORT, STRAY, CLOSED, BRAKE, DRIVE -> 10;
            default -> 20;
        });
    }

    private Pull inspect(ServerLevel server) {
        Direction nose = getBlockState().getValue(DemandFeederBlock.FACING);
        BlockPos pos = worldPosition.relative(nose);
        if (!TransportBlockEntity.available(server, pos) || !server.getBlockState(pos).is(ContentRegistry.BELT.get())
                || !(TransportBlockEntity.present(server, pos) instanceof TransportBlockEntity first))
            return Pull.stopped(Phase.LINE);
        if (first.hasCargo()) return Pull.stopped(Phase.BUSY);

        var traffic = new ArrayList<TransportBlockEntity>(REACH);
        Direction entering = nose;
        boolean descending = false;
        for (int n = 0; n <= REACH; n++) {
            if (!TransportBlockEntity.available(server, pos)) return Pull.stopped(Phase.LINE);
            var state = server.getBlockState(pos);
            var endpoint = TransportBlockEntity.present(server, pos);
            if (!descending && endpoint instanceof AssemblyBed jig) {
                supplyingLab = false;
                if (!jig.accepts(server, entering.getOpposite()) || !ComparatorOutput.canNotify(server, pos))
                    return Pull.stopped(Phase.LINE);
                return dispense(server, first, nose, jig::request, traffic);
            }
            if (!descending && endpoint instanceof SampleIntake lab) {
                supplyingLab = true;
                if (!ComparatorOutput.canNotify(server, pos)) return Pull.stopped(Phase.LINE);
                var request = dispense(server, first, nose, (world, trail, depth, stock, start) ->
                        samples(world, lab, trail, traffic, depth, stock, start), traffic);
                if (request.phase() == Phase.SENT) first.sampleSent(server, lab);
                return request;
            }
            if (n == REACH || !state.is(ContentRegistry.BELT.get())
                    || !(endpoint instanceof TransportBlockEntity belt) || belt.isRemoved()
                    || !ConveyorGeometry.admits(state, entering, descending, false))
                return Pull.stopped(Phase.LINE);
            if (belt.hasCargo()) traffic.add(belt);
            var slope = ConveyorGeometry.slope(state);
            if (slope != Slope.FLAT && (!TransportBlockEntity.available(server, pos.above()) || !server.isEmptyBlock(pos.above())))
                return Pull.stopped(Phase.CLOSED);
            entering = TransportBlock.output(state);
            pos = ConveyorGeometry.outlet(pos, entering, slope);
            if (!TransportBlockEntity.available(server, pos)) return Pull.stopped(Phase.LINE);
            descending = server.isEmptyBlock(pos);
            if (descending) pos = pos.below();
        }
        return Pull.stopped(Phase.LINE);
    }

    /// The analyzer asks for individual samples rather than grid positions.
    /// Count only the real pieces still moving on this feeder's belt. Requote
    /// the entire route when a rotary arm returns with a sample in its jaws.
    private static Pull samples(ServerLevel server, SampleIntake lab, List<ItemStack> trail,
                                List<TransportBlockEntity> carriers, int depth, Container stock, int cursor) {
        if (server.hasNeighborSignal(lab.getBlockPos())) return Pull.IDLE;
        int open = lab.room(server);
        if (open == 0) return Pull.READY;
        var ledger = ResearchLedger.get(server);
        if (ledger.request() == null) return Pull.IDLE;
        for (int i = 0; i < trail.size(); i++) {
            var held = trail.get(i);
            // Switching topics does not turn an ordered sample into a jam.
            // Unrelated parts on a shared line must still stop withdrawals.
            if (held.getCount() != 1 || !held.isComponentsPatchEmpty()
                    || lab.deficit(server, held.getItem()) == 0 && !carriers.get(i).sampleFor(server, lab))
                return Pull.STRAY;
        }
        if (trail.size() >= Math.min(open, depth)) return Pull.READY;

        Item missing = Items.AIR;
        int best = Integer.MAX_VALUE, selected = -1;
        for (var part : ledger.requirements()) {
            int due = lab.deficit(server, part);
            if (due == 0) continue;
            for (var held : trail) if (held.is(part)) due--;
            // The local belt and the factory-wide dispatch total overlap:
            // enforce both limits independently, never subtract items twice.
            if (due <= 0 || ledger.dispatch.covered(part, ledger.requested(part))) continue;
            if (missing == Items.AIR) missing = part;
            for (int i = 0; i < best && i < stock.getContainerSize(); i++) {
                int slot = (cursor + i) % stock.getContainerSize();
                if (PickerRoute.matches(stock.getItem(slot), part)) {
                    best = i;
                    selected = slot;
                    break;
                }
            }
        }
        if (selected >= 0) return Pull.pick(selected, stock.getItem(selected).getItem(), -1);
        return missing == Items.AIR ? Pull.READY : Pull.shortage(missing, -1);
    }

    private Pull dispense(ServerLevel server, TransportBlockEntity first, Direction nose, Order order,
                          List<TransportBlockEntity> carriers) {
        List<ItemStack> traffic = carriers.isEmpty() ? List.of() : new ArrayList<>(carriers.size());
        for (var carrier : carriers) traffic.add(carrier.cargo());
        var pos = worldPosition.relative(nose.getOpposite());
        if (FreightBay.online(server, pos) && TransportBlockEntity.present(server, pos) instanceof StockCarouselEntity arm) {
            var pull = arm.dispatch(server, this, first, nose, order, traffic, 1 << pitch);
            if (pull.phase() == Phase.SENT) {
                stamped = server.getGameTime();
                travel = TransportBlock.interval(first.getBlockState());
            }
            return pull;
        }
        var rack = FreightBay.find(server, pos);
        if (rack == null) return Pull.stopped(Phase.RACK);
        var pull = order.request(server, traffic, 1 << pitch, rack, cursor);
        int slot = pull.slot();
        if (slot < 0) return pull;
        var stock = rack.getItem(slot);
        var one = stock.copyWithCount(1);
        if (!one.is(pull.sample()) || !one.isComponentsPatchEmpty()
                || !ComparatorOutput.canSetItem(server, pos, rack, slot)
                || !first.receivePick(server, worldPosition, nose, one, false)) return Pull.stopped(Phase.CLOSED);

        // FreightBay exposes only local vanilla bins and our own stores.
        // Shrink in place before the belt update can notify observers.
        int before = stock.getCount();
        stock.shrink(1);
        if (!first.receivePick(server, worldPosition, nose, one, true)) {
            rack.setItem(slot, one.copyWithCount(before));
            return Pull.stopped(Phase.CLOSED);
        }
        rack.setChanged();
        cursor = (slot + 1) % rack.getContainerSize();
        stamped = server.getGameTime();
        travel = TransportBlock.interval(first.getBlockState());
        return pull;
    }

    private void publish(ServerLevel server) {
        var state = getBlockState();
        server.blockEntityChanged(worldPosition);
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    public Component read() {
        String key = KEY + phase.name().toLowerCase(Locale.ROOT);
        if (supplyingLab && (phase == Phase.SENT || phase == Phase.SHORT || phase == Phase.READY
                || phase == Phase.IDLE || phase == Phase.STRAY)) key += "_sample";
        return Component.translatable(key, target(), part.getDefaultInstance().getHoverName(), pocket + 1);
    }

    boolean installPitch(int setting) {
        if (setting < 0 || setting > 3) return false;
        pitch = setting;
        return true;
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("pitch", pitch);
        out.putInt("cursor", cursor);
        out.putLong("stamped", stamped);
        out.putInt("travel", travel);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        pitch = Math.clamp(in.getIntOr("pitch", 0), 0, 3);
        cursor = Math.clamp(in.getIntOr("cursor", 0), 0, 255);
        stamped = in.getLongOr("stamped", -100);
        travel = Math.clamp(in.getIntOr("travel", 8), 1, 20);
        phase = Phase.values()[Math.clamp(in.getIntOr("phase", 0), 0, Phase.values().length - 1)];
        pocket = Math.clamp(in.getIntOr("pocket", -1), -1, 8);
        supplyingLab = in.getBooleanOr("samples", false);
        part = in.read("part", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putLong("stamped", stamped);
        tag.putInt("pitch", pitch);
        tag.putInt("travel", travel);
        tag.putInt("phase", phase.ordinal());
        if (supplyingLab) tag.putBoolean("samples", true);
        tag.putInt("pocket", pocket);
        if (part != Items.AIR) tag.putString("part", BuiltInRegistries.ITEM.getKey(part).toString());
        return tag;
    }
}
