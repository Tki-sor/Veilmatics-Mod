package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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
import org.jspecify.annotations.Nullable;

/// The toothed belt drives one pawl; the pawl withdraws only when the
/// belt can take that exact piece. No virtual pipe, cargo cache or remote
/// inventory edits. A changed route is retraced at the next open tooth.
public final class DemandFeederEntity extends BlockEntity {
    public static final int REACH = 16;
    public enum Phase { LINE, IDLE, HOLD, RACK, STRAY, SHORT, SENT, READY, BUSY, CLOSED, SWING, BRAKE, DRIVE, DOCK }

    @FunctionalInterface
    interface Order {
        Pull request(ServerLevel level, List<ItemStack> traffic, int depth, Container stock, int cursor);
    }

    // A quotation lives only for the current server operation. The bench
    // is never retained across ticks, even during a stock arm's sweep.
    record Pull(Phase phase, int slot, Item sample, int pocket, @Nullable SampleIntake recipient,
                @Nullable BlockPos callTarget, int batch) {
        Pull(Phase phase, int slot, Item sample, int pocket, @Nullable SampleIntake recipient,
             @Nullable BlockPos callTarget) {
            this(phase, slot, sample, pocket, recipient, callTarget, phase == Phase.SENT ? 1 : 0);
        }

        Pull(Phase phase, int slot, Item sample, int pocket, @Nullable SampleIntake recipient) {
            this(phase, slot, sample, pocket, recipient, null);
        }

        static final Pull IDLE = stopped(Phase.IDLE), STRAY = stopped(Phase.STRAY), READY = stopped(Phase.READY);

        static Pull stopped(Phase kind) { return new Pull(kind, -1, Items.AIR, -1, null); }
        static Pull pick(int slot, Item part, int pocket) { return new Pull(Phase.SENT, slot, part, pocket, null); }
        static Pull shortage(Item part, int pocket) { return new Pull(Phase.SHORT, -1, part, pocket, null); }
    }

    private static final String KEY = "status.veilmatics.demand_feeder.";
    private int cursor;
    private int pitch;
    private boolean labWasLast;
    private Phase phase = Phase.LINE;
    private Item part = Items.AIR;
    private int pocket = -1;
    private long stamped = -100;
    private int travel = 8;
    private boolean busy;
    // The regulation dial means different things on the two kinds of line.
    // Reuse the routing pass; labels must not walk the conveyor every frame.
    private boolean supplyingLab, supplyingBay, returning, supplyingShop;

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
        String key = phase == Phase.LINE ? "feed_window" : supplyingShop ? "feed_machine_order" : supplyingLab ? "feed_samples"
                : supplyingBay ? "feed_bay" : "feed_sets";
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
            boolean wasSamples = supplyingLab, wasBay = supplyingBay, wasReturning = returning, wasShop=supplyingShop;
            var request = SignalLanes.held(server,worldPosition) ? Pull.stopped(Phase.HOLD) : inspect(server);
            if (isRemoved()) return;
            if (request.phase() == Phase.LINE) supplyingLab = supplyingBay = supplyingShop = false;
            if (wasSamples != supplyingLab || wasBay != supplyingBay || wasReturning != returning || wasShop!=supplyingShop
                    || phase != request.phase()
                    || pocket != request.pocket() || part != request.sample()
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
            case SHORT, STRAY, CLOSED, BRAKE, DRIVE, DOCK -> 10;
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

        var line = SupplyLine.feeder(server, worldPosition, nose);
        returning = false;supplyingShop=false;
        if (line == SupplyLine.MISSING) {
            var loop = ReturnLoop.find(server, worldPosition.relative(nose.getOpposite()));
            if (loop != null && loop.sender().equals(worldPosition)) {
                supplyingLab = false;
                returning = supplyingBay = true;
                return dispense(server, first, nose, loop::request, loop.line().traffic());
            }
        }
        var traffic = line.traffic();
        if(line.endpoint() instanceof BarFeedTray tray && BarRackCall.port(tray,line.flow())){
            supplyingBay=supplyingShop=true;supplyingLab=false;
            var answer=dispense(server,first,nose,(l,cargo,depth,stock,start)->
                FormedBoring.barCall(l,tray,traffic,depth,stock,start),traffic);
            if(answer.phase()==Phase.SENT)first.machiningSent(server,tray.getBlockPos());
            return answer;
        }
        if(line.endpoint() instanceof ProcessBuffer mouth && MachiningPortBlock.open(mouth.getBlockState(),line.flow().getOpposite())){
            supplyingLab=false;supplyingBay=true;supplyingShop=true;
            var answer=dispense(server,first,nose,(l,trail,depth,stock,start)->
                FormedBoring.request(l,mouth,line.flow().getOpposite(),trail,depth,stock,start),traffic);
            // A booked package belongs only to this physical shop mouth. Other workshops
            // and analyzers cannot intercept it even if a player cuts the conveyor.
            if(answer.phase()==Phase.SENT)first.machiningSent(server,mouth.getBlockPos());
            return answer;
        }
        supplyingBay = AssemblyCall.sink(server, line.endpoint());
        if (supplyingBay) {
            supplyingLab = false;
            if (line.pass().paused()) return Pull.stopped(Phase.HOLD);
            var order = dispense(server, first, nose, (world, trail, depth, stock, start) ->
                    AssemblyCall.request(world, line, trail, depth, stock, start), traffic);
            // A local blank must remain a physical workpiece, not a sealed
            // freight order. The receiving bin counts it through the tools.
            if (order.phase() == Phase.SENT && order.callTarget() != null && line.pass() == StockPass.DIRECT)
                first.assemblySent(server, order.callTarget(), true);
            return order;
        }
        if (line.endpoint() instanceof AssemblyBed jig) {
            supplyingLab = false;
            if (!jig.accepts(server, line.flow().getOpposite())) return Pull.stopped(Phase.LINE);
            return dispense(server, first, nose, jig::request, traffic);
        }
        if (line.suppliesSamples()) {
            supplyingLab = true;
            var request = dispense(server, first, nose, (world, trail, depth, stock, start) ->
                    relay(world, line, trail, depth, stock, start), traffic);
            if (request.phase() == Phase.SENT) {
                labWasLast = request.recipient() != null;
                if (labWasLast) first.sampleSent(server, request.recipient());
                else if (request.callTarget() != null) first.assemblySent(server, request.callTarget(), false);
            }
            return request;
        }
        return Pull.stopped(line == SupplyLine.CLOSED ? Phase.CLOSED : Phase.LINE);
    }

    /// Share one belt without treating an iron plate for a rig as a
    /// reserved sample, or letting either consumer starve the other.
    private Pull relay(ServerLevel server, SupplyLine line, List<ItemStack> trail, int depth,
                       Container stock, int start) {
        if (!(line.endpoint() instanceof FreightHubEntity hub))
            return samples(server, line, trail, depth, stock, start);
        for (var belt : line.traffic()) {
            if (belt.sampleTarget(server) == null && belt.assemblyTarget() == null) return Pull.STRAY;
        }
        if (trail.size() >= depth) return Pull.READY;
        var lab = labWasLast ? null : samples(server, line, trail, depth, stock, start);
        if (lab != null && lab.recipient() != null) return lab;
        var order = hub.storeRequest(server, trail, depth, stock, start);
        if (order == null || order.callTarget() == null) {
            if (lab == null) lab = samples(server, line, trail, depth, stock, start);
            if (order == null || lab.recipient() != null || order == Pull.IDLE && lab != Pull.IDLE) return lab;
        }
        supplyingLab = false;
        supplyingBay = true;
        return order;
    }

    /// The analyzer asks for individual samples rather than grid positions.
    /// Count only the real pieces still moving on this feeder's belt. Requote
    /// the entire route when a rotary arm returns with a sample in its jaws.
    static Pull samples(ServerLevel server, SupplyLine line, List<ItemStack> trail,
                                int depth, Container stock, int cursor) {
        var direct = line.endpoint() instanceof SampleIntake target ? target : null;
        if (direct != null && SignalLanes.held(server,direct.getBlockPos())) return Pull.IDLE;
        if (direct != null && direct.room(server) == 0) return Pull.READY;
        var ledger = ResearchLedger.get(server);
        if (ledger.request() == null) return Pull.IDLE;
        for (int i = 0; i < trail.size(); i++) {
            var held = trail.get(i);
            // Switching topics does not turn an ordered sample into a jam.
            // Unrelated parts on a shared line must still stop withdrawals.
            if (held.getCount() != 1 || !held.isComponentsPatchEmpty()) return Pull.STRAY;
            var carrier = line.traffic().get(i);
            if (direct != null && direct.deficit(server, held.getItem()) == 0 && !carrier.sampleFor(server, direct))
                return Pull.STRAY;
        }
        if (trail.size() >= depth) return Pull.READY;

        Item missing = Items.AIR, waiting = Items.AIR;
        int best = Integer.MAX_VALUE, selected = -1, batch = 0;
        SampleIntake recipient = null;
        for (var part : ledger.requirements()) {
            if (ledger.dispatch.covered(part, ledger.requested(part))) continue;
            var lab = direct == null ? line.recipient(server, part) : direct;
            if (lab == null) {
                if (waiting == Items.AIR) waiting = part;
                continue;
            }
            if (SignalLanes.held(server,lab.getBlockPos())) continue;
            int due = lab.deficit(server, part);
            if (due == 0) continue;
            int occupied = 0;
            for (var carrier : line.traffic()) {
                if (direct == null && !lab.getBlockPos().equals(carrier.sampleTarget(server))) continue;
                occupied++;
                if (carrier.cargo().is(part)) due--;
            }
            if (lab.room(server) <= occupied) continue;
            // The local belt and the factory-wide dispatch total overlap:
            // enforce both limits independently, never subtract items twice.
            if (due <= 0) continue;
            if (missing == Items.AIR) missing = part;
            for (int i = 0; i < best && i < stock.getContainerSize(); i++) {
                int slot = (cursor + i) % stock.getContainerSize();
                if (PickerRoute.matches(stock.getItem(slot), part)) {
                    best = i;
                    selected = slot;
                    recipient = lab;
                    batch = Math.min(lab.room(server) - occupied,
                            Math.min(due, ledger.dispatch.uncovered(part, ledger.requested(part))));
                    break;
                }
            }
        }
        if (selected >= 0) return new Pull(Phase.SENT, selected, stock.getItem(selected).getItem(), -1, recipient, null, batch);
        if (missing != Items.AIR) return Pull.shortage(missing, -1);
        return waiting == Items.AIR ? Pull.READY : new Pull(Phase.DOCK, -1, waiting, -1, null);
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
        if (supplyingShop && (phase == Phase.SENT || phase == Phase.SHORT || phase == Phase.READY || phase == Phase.IDLE))
            return Component.translatable(KEY+phase.name().toLowerCase(Locale.ROOT)+"_shop",part.getDefaultInstance().getHoverName());
        if (returning && (phase == Phase.SENT || phase == Phase.READY || phase == Phase.IDLE || phase == Phase.CLOSED))
            key += "_return";
        else if (supplyingBay && (phase == Phase.SENT || phase == Phase.SHORT || phase == Phase.READY
                || phase == Phase.IDLE || phase == Phase.CLOSED || phase == Phase.HOLD)) key += "_bay";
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
        supplyingBay = in.getBooleanOr("call", false);
        returning = in.getBooleanOr("returning", false);
        supplyingShop=in.getBooleanOr("shop",false);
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
        if (supplyingBay) tag.putBoolean("call", true);
        if (returning) tag.putBoolean("returning", true);
        if (supplyingShop) tag.putBoolean("shop", true);
        tag.putInt("pocket", pocket);
        if (part != Items.AIR) tag.putString("part", BuiltInRegistries.ITEM.getKey(part).toString());
        return tag;
    }
}
