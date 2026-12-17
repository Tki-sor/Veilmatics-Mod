package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import io.github.tki_sor.veilmatics.server.DemandFeederEntity.Pull;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/// Unload a cable car or receive a surface belt without letting two
/// terminals claim the same parcel. Only this block owns goods in transit.
/// The rest of the roller bed is formed of ordinary, breakable blocks.
public final class FreightHubEntity extends RopePortEntity {
    private static final int PER_EDGE = 4, RETRY = 12, RANGE = 12, PARTS = 24;
    private static final int DRAW_J = 1000, DRAW_TICKS = 10;
    public static final int RATED_W = (int) Electrical.watts(DRAW_J, DRAW_TICKS);
    public static final int LOAD_TICKS = PER_EDGE / 2;
    private static final int[] STILL = {};
    static final PlantShape FORM = new PlantShape(PARTS, RANGE,
            state -> state.getBlock() instanceof FreightHubBlock,
            state -> state.getBlock() instanceof FreightGalleryBlock || state.getBlock() instanceof FreightGateBlock,
            FreightHubEntity::joint);

    /// One loaded trip, including the inlet and the final roll onto the gate.
    public static int journeyTicks(int edges) { return PER_EDGE * edges + FreightGateEntity.SLIDE; }
    public static int journeyJ(int edges, int units) { return 20 * edges + 4 * units; }

    private record Route(BlockPos end, int[] faces) {
        int duration() { return journeyTicks(faces.length) - LOAD_TICKS - FreightGateEntity.SLIDE; }
        int cost(int units) { return journeyJ(faces.length, units); }
        Direction incoming() {
            return Direction.from3DDataValue(faces[faces.length - 1]).getOpposite();
        }
    }

    private record Delivery(Route route, FreightGateEntity gate, int space, int rank, int next) {}
    private enum Phase { IDLE, LOAD, WAIT, POWER, RUN, STOP, JOINT }
    private ItemStack load = ItemStack.EMPTY;
    private final SampleDispatch.Shipment samples = new SampleDispatch.Shipment();
    private @Nullable AssemblyTransit stockOrder;
    private DispatchSlip slip = DispatchSlip.NONE;

    private int credit, cursor;
    private PlantShape.@Nullable View map;
    private List<Route> routes = List.of();
    private @Nullable Route moving;
    private int amount;
    private long start, received;
    private int intake;
    private Phase phase = Phase.IDLE;

    // Client snapshots never stand in for inventory.
    private int[] legs = STILL;
    private Item article = Items.AIR;
    private int shown;
    public long receivedAt() { return received; }
    public int intake() { return intake; }
    public float entry(long now, float partial) {
        return phase == Phase.LOAD && intake != 0 ? Math.clamp((now - received + partial) * .5f, 0, 1) : 1;
    }
    public int length() { return legs.length; }
    public Direction face(int i) { return Direction.from3DDataValue(legs[i]); }
    public DispatchSlip slip() { return slip; }
    public Item article() { return article; }
    public int pieces() { return shown; }
    public boolean blocked() { return phase == Phase.WAIT || phase == Phase.JOINT; }
    public boolean powerless() { return phase == Phase.POWER || phase == Phase.STOP; }
    public boolean paused() { return phase == Phase.STOP; }
    public boolean disconnected() { return phase == Phase.JOINT; }
    public float travel(long now, float partial) {
        return legs.length == 0 ? 0 : Math.clamp((now - start + partial) / PER_EDGE, 0, legs.length - .5f);
    }

    public FreightHubEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.FREIGHT_HUB_ENTITY.get(), pos, state);
    }

    public static @Nullable FreightHubEntity at(ServerLevel level, BlockPos pos) {
        return TransportBlockEntity.present(level, pos) instanceof FreightHubEntity it && !it.isRemoved() ? it : null;
    }

    boolean clearForRemoval() { return load.isEmpty() && credit == 0 && moving == null; }

    public static void changed(Level level, BlockPos pos) { FORM.changed(level, pos); }

    static boolean joint(BlockState a, Direction side, BlockState b) {
        if (!side.getAxis().isHorizontal()) return false;
        if (a.getBlock() instanceof FreightGateBlock && b.getBlock() instanceof FreightGateBlock) return false;
        return (!(a.getBlock() instanceof FreightGateBlock) || a.getValue(FreightGateBlock.FACING) != side)
                && (!(b.getBlock() instanceof FreightGateBlock) || b.getValue(FreightGateBlock.FACING) != side.getOpposite());
    }

    /// One breadth-first pass per edited structure; no inventory reads or
    /// chunk loads while building paths. Gates are destinations, not shortcuts.
    private List<Route> paths(ServerLevel level, PlantShape.View shape) {
        if (!shape.active()) return List.of();
        var todo = new ArrayDeque<BlockPos>();
        var unvisited = new HashSet<>(shape.parts());
        var paths = new HashMap<BlockPos, int[]>();
        var found = new ArrayList<Route>();
        todo.add(worldPosition);
        paths.put(worldPosition, STILL);
        while (!todo.isEmpty()) {
            var pos = todo.removeFirst();
            var state = PowerCableBlock.loaded(level, pos);
            if (state == null) continue;
            var before = paths.get(pos);
            for (var side : Direction.Plane.HORIZONTAL) {
                var next = pos.relative(side);
                if (!unvisited.contains(next)) continue;
                var other = PowerCableBlock.loaded(level, next);
                if (other == null || !joint(state, side, other)) continue;
                unvisited.remove(next);
                int[] via = Arrays.copyOf(before, before.length + 1);
                via[before.length] = side.get3DDataValue();
                if (other.getBlock() instanceof FreightGateBlock) found.add(new Route(next, via));
                else {
                    paths.put(next, via);
                    todo.addLast(next);
                }
            }
        }
        found.sort(Comparator.comparing(Route::end));
        return List.copyOf(found);
    }

    private void refresh(ServerLevel level) {
        var current = FORM.read(level, worldPosition);
        if (current == map) return;
        routes = paths(level, current);
        map = current;
        // A cable may be repaired while a rail is in flight. An unchanged
        // route can finish, even if a different branch was attached.
        if (moving != null) {
            for (var route : routes) {
                if (route.end.equals(moving.end) && Arrays.equals(route.faces, moving.faces)) {
                    moving = route;
                    return;
                }
            }
            moving = null;
        }
    }

    private @Nullable Delivery choose(ServerLevel level, ItemStack cargo, boolean allowSlide,
                                      boolean research, @Nullable BlockPos addressee,
                                      @Nullable BlockPos warehouse) {
        refresh(level);
        Delivery best = null;
        boolean clearing = false;
        for (int i = 0; i < routes.size(); i++) {
            int index = (cursor + i) % routes.size();
            var route = routes.get(index);
            if (!FreightBay.online(level, route.end)
                    || !(TransportBlockEntity.present(level, route.end) instanceof FreightGateEntity gate)
                    || gate.isRemoved()) continue;
            int rank = gate.rank(cargo);
            if (rank < 0 || best != null && best.rank >= rank) continue;
            // An order is not stock for an adjacent catch-all crate. If
            // its own dock is busy, the belt waits with the actual sample.
            if (warehouse != null && !gate.leadsTo(level, warehouse)) continue;
            if (research || addressee != null) {
                var lab = gate.laboratory(level);
                if (lab == null || addressee != null && !lab.getBlockPos().equals(addressee)) continue;
            }
            int space = gate.room(level, cargo);
            if (space <= 0) {
                if (allowSlide && rank > 0 && gate.unloading(level)) clearing = true;
                continue;
            }
            best = new Delivery(route, gate, space, rank, index + 1);
            if (rank > 0) break;
        }
        return clearing && best != null && best.rank == 0 ? null : best;
    }

    @Override boolean connected(ServerLevel level) {
        var station = PowerCableBlock.loaded(level, worldPosition.above());
        return station != null && station.getBlock() instanceof RopewayStationBlock;
    }

    record Offer(int room, @Nullable SampleIntake lab) {
        private static final Offer BLOCKED = new Offer(0, null);
    }

    Offer offer(ServerLevel level, ItemStack cargo) {
        return offer(level, cargo, false, null, null);
    }

    /// Quote only stocked bridges reached from this yard. Keep the exact
    /// destination until the last belt; another bin may want the same part.
    @Nullable Pull storeRequest(ServerLevel level, List<ItemStack> trail, int depth, Container stock, int start) {
        return destination(level, Items.AIR, (line, filter) ->
                AssemblyCall.request(level, line, trail, depth, stock, start, filter));
    }

    @Nullable Pull pickStock(ServerLevel level, Item passing) {
        return destination(level, passing, (line, filter) ->
                RestockCall.pick(level, line.endpoint(), passing == Items.AIR ? filter : passing));
    }

    @FunctionalInterface
    private interface Requisition { Pull choose(SupplyLine line, Item filter); }

    private @Nullable Pull destination(ServerLevel level, Item passing, Requisition order) {
        if (!load.isEmpty() || isRemoved() || level.hasNeighborSignal(worldPosition)) return null;
        refresh(level);
        Pull offer = null;
        for (int i = 0; i < routes.size(); i++) {
            var outlet = routes.get((cursor + i) % routes.size()).end;
            if (!FreightBay.online(level, outlet)
                    || !(TransportBlockEntity.present(level, outlet) instanceof FreightGateEntity gate)
                    || gate.isRemoved()) continue;
            if (passing != Items.AIR && gate.sample() != Items.AIR && gate.sample() != passing) continue;
            var line = gate.lastMile(level);
            if (!AssemblyCall.sink(level, line.endpoint())) continue;
            // A sorter on a passing line must decide before the item
            // crosses its junction. There is at least one approach belt:
            // the previous single article can finish sliding onto the last
            // mile while this one comes down it. Never give an unfiltered
            // pull or a stopped dock this head start.
            boolean clearing = passing != Items.AIR && gate.pieces() <= 1 && gate.unloading(level);
            if (gate.pieces() != 0 && !clearing || level.hasNeighborSignal(outlet)) {
                if (offer == null) offer = Pull.stopped(DemandFeederEntity.Phase.CLOSED);
                continue;
            }
            var next = order.choose(line, gate.sample());
            if (next.callTarget() != null) {
                if (!clearing && gate.room(level, next.sample().getDefaultInstance()) == 0) {
                    if (offer == null) offer = Pull.stopped(DemandFeederEntity.Phase.CLOSED);
                    continue;
                }
                if (gate.sample() != Items.AIR) return next;
                if (offer == null || offer.callTarget() == null) offer = next;
            } else if (offer == null || offer == Pull.IDLE) offer = next;
        }
        return offer;
    }

    /// Quote a physical destination before a feeder takes an item. This
    /// read never advances the round-robin pointer, charges or moves stock.
    @Nullable SampleIntake sampleOutlet(ServerLevel level, ItemStack one) {
        return offer(level, one, true, null, null).lab;
    }

    Offer offer(ServerLevel level, ItemStack cargo, boolean research, @Nullable BlockPos addressee,
                        @Nullable BlockPos warehouse) {
        if (!load.isEmpty() || isRemoved() || level.hasNeighborSignal(worldPosition)
                || CraneManifest.direct(cargo) == null) return Offer.BLOCKED;
        var next = choose(level, cargo, true, research, addressee, warehouse);
        if (next == null) return Offer.BLOCKED;
        return new Offer(Math.min(next.space, Math.min(RopeSpan.BATCH, cargo.getMaxStackSize())),
                next.gate.laboratory(level));
    }

    @Override int room(ServerLevel level, ItemStack cargo) { return offer(level, cargo).room; }

    @Override ItemStack ready(ServerLevel level) { return ItemStack.EMPTY; }
    @Override void release(ServerLevel level, int count) {}

    @Override void land(ServerLevel level, ItemStack cargo) {
        land(level, cargo, offer(level, cargo));
    }

    void land(ServerLevel level, ItemStack cargo, Offer quoted, @Nullable AssemblyTransit order) {
        stockOrder = order;
        accept(level, cargo, arrivalLane(level, Direction.NORTH), quoted);
    }

    void land(ServerLevel level, ItemStack cargo, Offer quoted) {
        land(level, cargo, quoted, null);
    }

    private void accept(ServerLevel level, ItemStack cargo, int direction, Offer quoted) {
        if (stockOrder == null) samples.book(level, quoted.lab, cargo);
        received = level.getGameTime();
        intake = direction;
        load = cargo;
        update(level, Phase.LOAD, true);
        schedule(level, LOAD_TICKS);
    }

    Offer incoming(ServerLevel level, BlockPos belt, ItemStack one, @Nullable BlockPos addressee,
                   @Nullable BlockPos warehouse) {
        if (one.getCount() != 1 || belt.getY() != worldPosition.getY()
                || worldPosition.distManhattan(belt) != 1) return Offer.BLOCKED;
        return offer(level, one, false, addressee, warehouse);
    }

    void collect(ServerLevel level, ItemStack one, Direction from, Offer quoted, @Nullable AssemblyTransit order) {
        stockOrder = order;
        accept(level, one, -from.get3DDataValue(), quoted);
    }

    private void schedule(ServerLevel level, int ticks) {
        if (!isRemoved() && !load.isEmpty()) level.scheduleTick(worldPosition, getBlockState().getBlock(), ticks);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            samples.resume(server, worldPosition);
            if (stockOrder != null) stockOrder.resume(server);
            schedule(server, 1);
        }
    }

    @Override public void setRemoved() {
        if (level instanceof ServerLevel server) {
            samples.suspend(server);
            if (stockOrder != null) stockOrder.release(server);
        }
        super.setRemoved();
    }

    private void update(ServerLevel server, Phase status, boolean force) {
        if (status == phase && !force) return;
        phase = status;
        server.blockEntityChanged(worldPosition);
        server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    void step(ServerLevel server) {
        if (load.isEmpty() || isRemoved()) return;
        long now = server.getGameTime();
        refresh(server);
        var warehouse = stockOrder == null ? null : stockOrder.destination(load);
        var recipient = samples.destination(server, load);
        if (moving != null) {
            var leg = moving;
            if (now >= start && now - start < leg.duration()) {
                schedule(server, (int) (start + leg.duration() - now));
                return;
            }
            moving = null;
            if (FreightBay.online(server, leg.end)
                    && TransportBlockEntity.present(server, leg.end) instanceof FreightGateEntity gate
                    && !gate.isRemoved() && gate.rank(load) >= 0
                    && (warehouse == null || gate.leadsTo(server, warehouse))
                    && (recipient == null || gate.serves(server, recipient))
                    && gate.room(server, load) >= amount) {
                samples.clear(server);
                ItemStack parcel = load.split(amount);
                credit -= leg.cost(CraneManifest.units(parcel));
                server.blockEntityChanged(worldPosition);
                var order = stockOrder;
                stockOrder = order == null ? null : order.remainder(load);
                gate.land(server, parcel, leg.incoming(), order);
                if (routes.size() > 1) PlantMilestone.SORTED.earn(server);
                intake = 0;
                if (isRemoved()) return;
                update(server, load.isEmpty() ? Phase.IDLE : Phase.LOAD, true);
                schedule(server, LOAD_TICKS);
                return;
            }
        }
        if (server.hasNeighborSignal(worldPosition)) {
            update(server, Phase.STOP, false);
            schedule(server, RETRY);
            return;
        }
        var pick = choose(server, load, phase == Phase.LOAD, false, recipient, warehouse);
        if (pick == null) {
            update(server, routes.isEmpty() ? Phase.JOINT : Phase.WAIT, false);
            schedule(server, RETRY);
            return;
        }
        amount = Math.min(load.getCount(), pick.space);
        int need = pick.route.cost(CraneManifest.units(load.copyWithCount(amount)));
        if (credit < need) {
            int paid = PowerCableBlock.transfer(server, worldPosition, null, Math.min(DRAW_J, need - credit), DRAW_J, true);
            if (isRemoved()) return;
            if (paid > 0) {
                credit += paid;
                server.blockEntityChanged(worldPosition);
            }
            if (credit < need) {
                update(server, Phase.POWER, false);
                schedule(server, DRAW_TICKS);
                return;
            }
        }
        // A reroute can change the real outlet. Never keep a sample claim
        // on goods that are now headed to an ordinary inventory.
        var lab = pick.gate.laboratory(server);
        if (lab == null || !samples.boundFor(server, lab, load)) {
            if (amount == load.getCount()) samples.book(server, lab, load);
            else samples.clear(server);
        }
        cursor = pick.next;
        moving = pick.route;
        start = now;
        update(server, Phase.RUN, true);
        schedule(server, moving.duration());
    }

    Component status(ServerLevel level) {
        refresh(level);
        var state = map == null ? PlantShape.Status.EMPTY : map.status();
        String key = state != PlantShape.Status.READY ? state.name() : routes.isEmpty() ? "EMPTY" : phase.name();
        return Component.translatable("status.veilmatics.freight_hub." + key.toLowerCase(java.util.Locale.ROOT),
                routes.size(), load.getCount(), map == null ? 0 : map.parts().size() - routes.size());
    }

    /// Never pull stock back from a moving deck. The idle bank retains
    /// energy already drawn from the grid; only a completed leg spends it.
    ItemStack reclaim(ServerLevel server) {
        if (load.isEmpty() || moving != null || isRemoved()
                || (phase != Phase.WAIT && phase != Phase.POWER && phase != Phase.STOP && phase != Phase.JOINT))
            return ItemStack.EMPTY;
        var saved = releaseLoad(server);
        intake = amount = 0;
        update(server, Phase.IDLE, true);
        return saved;
    }

    private ItemStack releaseLoad(ServerLevel server) {
        var saved = load;
        load = ItemStack.EMPTY;
        samples.clear(server);
        if (stockOrder != null) {
            stockOrder.release(server);
            stockOrder = null;
        }
        return saved;
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server && !load.isEmpty())
            Block.popResource(server, pos, releaseLoad(server));
        super.preRemoveSideEffects(pos, state);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("visible", load.getCount());
        DispatchSlip.stamp(tag, samples.stamped(load), stockOrder != null && stockOrder.carries(load));
        tag.putInt("mode", phase.ordinal());
        if (phase == Phase.LOAD && intake != 0) {
            tag.putInt("intake", intake);
            tag.putLong("entry", received);
        }
        if (!load.isEmpty()) tag.putString("article", BuiltInRegistries.ITEM.getKey(load.getItem()).toString());
        if (moving != null) {
            tag.putLong("start", start);
            tag.putIntArray("path", moving.faces);
        }
        return tag;
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.store("stock", ItemStack.OPTIONAL_CODEC, load);
        samples.save(out);
        if (stockOrder != null) stockOrder.save(out, load);
        out.putInt("bill", credit);
        out.putInt("turn", cursor);
    }

    @Override protected void loadAdditional(ValueInput in) {
        int count = in.getIntOr("visible", -1);
        slip = DispatchSlip.read(in);
        if (count >= 0) {
            shown = count;
            intake = in.getIntOr("intake", 0);
            received = in.getLongOr("entry", 0);
            article = in.read("article", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
            start = in.getLongOr("start", 0);
            legs = in.getIntArray("path").orElse(STILL);
            phase = Phase.values()[Math.clamp(in.getIntOr("mode", 0), 0, Phase.values().length - 1)];
            return;
        }
        super.loadAdditional(in);
        load = in.read("stock", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        stockOrder = AssemblyTransit.read(in, worldPosition, load);
        if (stockOrder == null) samples.load(in, load);
        credit = Math.clamp(in.getIntOr("bill", 0), 0, 65536);
        cursor = Math.clamp(in.getIntOr("turn", 0), 0, PARTS);
        moving = null;
        map = null;
    }
}
