package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.HoistChain;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel.Phase;
import java.util.HashSet;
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

/// A single travelling inventory. Never place a second copy at an endpoint or
/// create an item entity during normal operation. Empty frames never tick.
public final class BridgeCraneEntity extends BlockEntity {
    private static final String PREFIX = "status.veilmatics.crane.";
    private static final int DEFAULT_LOT = 16;

    public enum Status {
        READY, MOVING, WAIT_POWER, STOPPED, EMPTY, FULL, NO_SOURCE, NO_DESTINATION,
        NO_RAIL, CONFLICT, TOO_LONG, DETACHED, OBSTACLE, OFFLINE, UNKNOWN,
        STOCKED, STATION_CHANGED, STATION_HELD, WHOLE_LOT;
        public Component label() {
            return Component.translatable(PREFIX + name().toLowerCase(Locale.ROOT));
        }
    }

    private OverheadTravel travel = OverheadTravel.HOME;
    private ItemStack cargo = ItemStack.EMPTY;
    private @Nullable Identifier filter;
    private int limit = DEFAULT_LOT;
    private int creditJ;
    private int runway;
    private HoistChain chain = HoistChain.STANDARD;
    private boolean ordered;
    private int lastSource = -1;
    private long started = -1;
    private Status status = Status.READY;

    public BridgeCraneEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.BRIDGE_CRANE_ENTITY.get(), pos, state);
    }

    public HoistChain chain() { return chain; }
    public OverheadTravel travel() { return travel; }

    /// An empty approach must not announce a delivery at the far stop.
    int progress() {
        return switch (travel.phase()) {
            case RELEASE, SEEK, DESCEND, ABORT -> 1 + 14 * travel.column() / Math.max(1, runway);
            default -> travel.signal();
        };
    }
    public Status status() { return status; }
    public long started() { return started; }
    public ItemStack cargo() { return cargo.copy(); }
    public int cargoSize() { return cargo.getCount(); }

    /// The sling displays individual layers even when the load is a full stack.
    public @Nullable Item plainLayer() {
        return !cargo.isEmpty() && cargo.isComponentsPatchEmpty() ? cargo.getItem() : null;
    }

    public Direction direction() { return getBlockState().getValue(BridgeCraneBlock.FACING); }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && !server.getBlockTicks().hasScheduledTick(worldPosition, getBlockState().getBlock()))
            server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    void sample(ServerLevel level, ItemStack held) {
        // Changing a setting while travelling affects the next pickup, never this parcel.
        filter = held.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(held.getItem());
        limit = held.isEmpty() ? DEFAULT_LOT : Math.clamp(held.getCount(), 1, 64);
        changed(level, false);
    }

    int batchLimit() { return limit; }

    @Nullable Item selected() {
        return filter == null ? null : BuiltInRegistries.ITEM.getOptional(filter).orElse(Items.AIR);
    }

    public Component readout() {
        Item sample = selected();
        var mode = sample == null ? Component.translatable(PREFIX + "any")
                : sample == Items.AIR ? Status.UNKNOWN.label() : sample.getDefaultInstance().getHoverName();
        if (!cargo.isEmpty()) {
            return Component.translatable(PREFIX + "laden", cargo.getHoverName(), cargo.getCount(),
                    travel.column(), travel.span(), status.label());
        }
        return Component.translatable(PREFIX + "order", mode, limit, status.label());
    }

    private boolean live(ServerLevel level) {
        return !isRemoved() && getLevel() == level
                && TransportBlockEntity.present(level, worldPosition) == this;
    }

    private void changed(ServerLevel level, boolean comparator) {
        if (!live(level)) return;
        var state = getBlockState();
        level.blockEntityChanged(worldPosition);
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        if (comparator) ComparatorOutput.updateTransport(level, worldPosition, state.getBlock());
    }

    boolean parkedForRemoval() {
        return atHome() && cargo.isEmpty() && creditJ == 0 && !ordered && runway == 0 && status != Status.UNKNOWN;
    }

    private boolean atHome() { return travel.phase() == Phase.HOME; }

    int step(ServerLevel level) {
        long now = level.getGameTime();
        if (started > now) started = now;
        if (!atHome() && started >= 0 && now - started < OverheadTravel.PERIOD)
            return (int) (OverheadTravel.PERIOD - (now - started));
        int signal = progress();
        var before = travel;
        var winding = chain;
        var previous = status;
        int held = creditJ;
        run(level, now);
        if (before != travel || winding != chain || status != previous) changed(level, signal != progress());
        else if (creditJ != held) level.blockEntityChanged(worldPosition);
        return atHome() && status != Status.WAIT_POWER ? OverheadTravel.IDLE_TICKS : OverheadTravel.PERIOD;
    }

    private void run(ServerLevel level, long now) {
        if (!live(level) || !level.isAreaLoaded(worldPosition, 2)) {
            status = Status.OFFLINE;
            return;
        }
        if (travel.loaded() != !cargo.isEmpty() || atHome() && selected() == Items.AIR) {
            status = Status.UNKNOWN;
            return;
        }
        if (level.hasNeighborSignal(worldPosition)) {
            status = Status.STOPPED;
            return;
        }
        int span = trace(level);
        if (span == 0) return;
        if (atHome()) {
            dispatch(level, span, now);
        } else if (!shaftOpen(level, travel.column(), chain.depth(travel.phase()))) {
            // Hold a paid step. Opening the shaft resumes exactly this lift.
            return;
        } else if (chain.extendsStroke(travel.phase())) {
            int cost = chain.extensionCost(travel.phase());
            if (!pay(level, cost) || !live(level) || trace(level) != span
                    || !shaftOpen(level, travel.column(), chain.depth(travel.phase()))) return;
            creditJ -= cost;
            chain = chain.extend(travel.phase());
            started = now;
            status = Status.MOVING;
        } else if (travel.phase() == Phase.SEEK && travel.column() == travel.span()) {
            var plate = level.getBlockState(worldPosition.relative(direction(), travel.column()).above());
            if (collects(plate) && CraneStopBlock.depth(plate) == chain.pickup()
                    && shaftOpen(level, travel.column(), chain.pickup())) {
                advance(travel.advance(), now);
            } else if (pay(level, OverheadTravel.EMPTY_J) && live(level) && trace(level) == span) {
                // The bay was rebuilt on approach. Do not lower into the new
                // space, nor leave an empty hook blocking other senders.
                lastSource = travel.column();
                move(new OverheadTravel(Phase.BACK, travel.column() - 1, travel.span()), now, OverheadTravel.EMPTY_J);
            }
        } else if (travel.phase() == Phase.OUT && travel.column() == travel.span()) {
            var plate = level.getBlockState(worldPosition.relative(direction(), travel.column()).above());
            if (CraneStopBlock.depth(plate) != chain.delivery()) status = Status.STATION_CHANGED;
            else if (shaftOpen(level, travel.column(), chain.delivery())) advance(travel.advance(), now);
        } else if (travel.phase() == Phase.DESCEND) {
            var pickup = inspect(level, travel.column(), span);
            if (pickup != null && pickup.depth() != chain.pickup()) {
                status = Status.STATION_CHANGED;
                pickup = null;
            }
            load(level, travel.column(), span, now, pickup);
        } else if (travel.phase() == Phase.LOWER) {
            drop(level, now);
        } else if (pay(level, travel.nextCost()) && live(level)) {
            advance(travel.advance(), now);
        }
    }

    /// End buffers are visual only. A stopped car does not retarget to a new
    /// warehouse if the track is shortened, extended or joined to a second motor.
    private int trace(ServerLevel level) {
        Direction side = direction();
        int span = 0;
        for (int i = 0; i <= OverheadTravel.MAX_SPAN + 1; i++) {
            var pos = worldPosition.relative(side, i);
            if (!TransportBlockEntity.available(level, pos)) return refuse(Status.OFFLINE);
            var state = level.getBlockState(pos);
            if (i > 0) {
                if (!CraneRailBlock.continuous(state, side)) {
                    if (state.getBlock() instanceof BridgeCraneBlock && state.getValue(BridgeCraneBlock.FACING) == side.getOpposite())
                        return refuse(Status.CONFLICT);
                    break;
                }
                if (i > OverheadTravel.MAX_SPAN) return refuse(Status.TOO_LONG);
                span = i;
            }
            if (!level.isInWorldBounds(pos.below()) || !level.getBlockState(pos.below()).isAir())
                return refuse(Status.OBSTACLE);
        }
        if (!atHome() && span != runway) return refuse(Status.DETACHED);
        if (span == 0) return refuse(Status.NO_RAIL);
        return span;
    }

    private int refuse(Status cause) {
        status = cause;
        return 0;
    }

    private @Nullable Container store(ServerLevel level, BlockPos pos, Status missing) {
        var bay = FreightBay.find(level, pos);
        if (bay == null) status = FreightBay.online(level, pos) ? missing : Status.OFFLINE;
        return bay;
    }

    /// The first clearance cell is common to every position on a live
    /// runway and was verified in trace. Extra drops stay in this chunk.
    private boolean shaftOpen(ServerLevel level, int column, int depth) {
        if (depth == HoistChain.SHALLOW) return true;
        var beam = worldPosition.relative(direction(), column);
        if (!level.isInWorldBounds(beam.below(depth))) {
            status = Status.OBSTACLE;
            return false;
        }
        for (int distance = HoistChain.SHALLOW; distance < depth; distance++) {
            if (!level.getBlockState(beam.below(distance)).isAir()) {
                status = Status.OBSTACLE;
                return false;
            }
        }
        return true;
    }

    private record Pick(int slot, int count, int target, boolean posted, int depth) {}

    /// A signed column owns its product even when full or held by redstone.
    /// Try the next matching card, not the unlabelled end bin. On a plain line
    /// the claimed set is never allocated and the old slot-order policy applies.
    private @Nullable Pick plan(ServerLevel level, Container source, int span, int col,
                                @Nullable CraneStopEntity collection) {
        Item key = selected();
        int loose = limit;
        if (key == Items.AIR || collection != null && collection.item() == Items.AIR) {
            status = Status.UNKNOWN;
            return null;
        }
        if (collection != null && collection.item() != null) {
            if (key != null && key != collection.item()) {
                status = Status.EMPTY;
                return null;
            }
            key = collection.item();
            loose = Math.min(loose, collection.goal());
        }
        HashSet<Item> claimed = null;
        Status waiting = Status.EMPTY;
        int order = CraneIndexerBlock.order(level.getBlockState(worldPosition.above()), span);
        // If scanning out of sequence, revisit an unsigned end bay only
        // after every posted (including held) station has claimed its stock.
        int passes = order == 0 ? span : span + 1;
        for (int step = 1; step <= passes; step++) {
            int i = CraneIndexerBlock.column(order, span, step);
            var pos = worldPosition.relative(direction(), i);
            var above = pos.above();
            Item request = null;
            CraneStopEntity stop = null;
            var sign = level.getBlockState(above);
            if (collects(sign)) {
                if (i == span && waiting == Status.EMPTY) waiting = Status.NO_DESTINATION;
                continue;
            }
            if (sign.getBlock() instanceof CraneStopBlock) {
                if (!(TransportBlockEntity.present(level, above) instanceof CraneStopEntity marker)
                        || !level.isAreaLoaded(above, 1)) {
                    status = Status.OFFLINE;
                    return null;
                }
                request = marker.item();
                if (request == Items.AIR) {
                    status = Status.UNKNOWN;
                    return null;
                }
                if (request != null) {
                    stop = marker;
                    if (claimed == null) claimed = new HashSet<>();
                    claimed.add(request);
                    if (key != null && key != request) continue;
                }
            }
            // A later pickup cannot deliver backwards. Upstream orders
            // still claim their goods; never leak them to an unposted tail.
            if (i <= col || (stop == null ? step < passes : step > span)) continue;
            Container bin = null;
            int room = -1;
            for (int slot = 0; slot < source.getContainerSize(); slot++) {
                var unit = source.getItem(slot);
                Item article = key == null && stop == null
                        ? CraneManifest.direct(unit) : CraneManifest.article(unit);
                if (article == null || key != null && key != article) continue;
                if (request != null ? article != request : claimed != null && claimed.contains(article)) continue;
                if (bin == null) {
                    if (stop != null && level.hasNeighborSignal(above)) {
                        if (waiting == Status.EMPTY) waiting = Status.STATION_HELD;
                        break;
                    }
                    int depth = CraneStopBlock.depth(sign);
                    if (!shaftOpen(level, i, depth)) {
                        if (waiting == Status.EMPTY) waiting = status;
                        break;
                    }
                    bin = store(level, pos.below(depth), Status.NO_DESTINATION);
                    if (bin == null) {
                        if (waiting == Status.EMPTY) waiting = status;
                        break;
                    }
                }
                if (stop != null) {
                    if (room < 0) room = stop.missing(bin, article);
                    if (room == 0) {
                        if (waiting == Status.EMPTY) waiting = Status.STOCKED;
                        break;
                    }
                    // Don't split a sealed bundle or strand it on the hook.
                    // A later slot may hold a smaller lot or loose goods.
                    if (unit.getItem() != article && CraneManifest.units(unit) > room) {
                        if (waiting == Status.EMPTY) waiting = Status.WHOLE_LOT;
                        continue;
                    }
                }
                int space = FreightBay.capacity(bin, unit);
                if (space > 0) {
                    int n = Math.min(unit.getCount(), Math.min(space, loose));
                    return new Pick(slot, room < 0 ? n : Math.min(n, room), i, request != null, CraneStopBlock.depth(sign));
                }
                if (waiting == Status.EMPTY) waiting = Status.FULL;
                // Loose stock may still stack into an otherwise full warehouse.
            }
        }
        status = waiting;
        return null;
    }

    private record Consignment(Container source, Pick pick, @Nullable CraneStopEntity plate, int depth) {}

    /// Rotate the first chance to ship, not the order in which bays receive.
    /// Column zero is still the only source on an unmarked rail.
    private void dispatch(ServerLevel level, int span, long now) {
        int first = (lastSource + 1) % span;
        Status waiting = null;
        for (int pass = 0; pass < span; pass++) {
            int col = (first + pass) % span;
            if (col != 0 && !collects(level.getBlockState(worldPosition.relative(direction(), col).above())))
                continue;
            var choice = inspect(level, col, span);
            if (choice == null) {
                // A planned but as yet unbuilt bay should never mask a
                // real bay that is open and simply waiting on new cargo.
                if (waiting == null || waiting == Status.NO_SOURCE
                        || waiting == Status.EMPTY && status != Status.NO_SOURCE) waiting = status;
                continue;
            }
            if (col == 0) {
                load(level, 0, span, now, choice);
                return;
            }
            // Hoisting the open jaws costs no power. First prove there is
            // enough to leave the dock; the first SEEK step uses this credit.
            if (!pay(level, OverheadTravel.EMPTY_J) || !live(level) || trace(level) != span) return;
            var checked = inspect(level, col, span);
            if (checked == null) return;
            chain = new HoistChain(checked.depth(), HoistChain.SHALLOW, 0);
            runway = span;
            move(OverheadTravel.approach(col), now, 0);
            return;
        }
        status = waiting == null ? Status.EMPTY : waiting;
    }

    private static boolean collects(BlockState state) {
        return state.getBlock() instanceof CraneStopBlock && state.getValue(CraneStopBlock.SOURCE);
    }

    private @Nullable Consignment inspect(ServerLevel level, int col, int span) {
        var rail = worldPosition.relative(direction(), col);
        CraneStopEntity card = null;
        if (col != 0) {
            var above = rail.above();
            if (!collects(level.getBlockState(above))) {
                status = Status.STATION_CHANGED;
                return null;
            }
            if (!(TransportBlockEntity.present(level, above) instanceof CraneStopEntity sign)
                    || !level.isAreaLoaded(above, 1)) {
                status = Status.OFFLINE;
                return null;
            }
            if (level.hasNeighborSignal(above)) {
                status = Status.STATION_HELD;
                return null;
            }
            card = sign;
        }
        int depth = card == null ? HoistChain.SHALLOW : CraneStopBlock.depth(card.getBlockState());
        if (!shaftOpen(level, col, depth)) return null;
        var source = store(level, rail.below(depth), Status.NO_SOURCE);
        if (source == null) return null;
        var choice = plan(level, source, span, col, card);
        return choice == null ? null : new Consignment(source, choice, card, depth);
    }

    /// A boiler can draw fuel from the source during payment. Nothing is
    /// reserved while the trolley travels or awaits power: a missing order,
    /// changed card or full receiver sends an empty carriage home.
    private void load(ServerLevel level, int col, int span, long now, @Nullable Consignment before) {
        if (before != null) {
            if (!pay(level, travel.nextCost()) || !live(level) || trace(level) != span) return;
            var plan = inspect(level, col, span);
            if (plan != null && plan.source() == before.source() && plan.plate() == before.plate()
                    && plan.depth() == before.depth()) {
                var choice = plan.pick();
                var source = plan.source();
                var actual = source.getItem(choice.slot());
                cargo = actual.copyWithCount(choice.count());
                runway = span;
                chain = new HoistChain(plan.depth(), choice.depth(), 0);
                ordered = choice.posted();
                lastSource = col;
                advance(col == 0 ? OverheadTravel.pick(choice.target()) : travel.collect(choice.target()), now);
                // Establish a single owner before any comparator callback.
                source.setItem(choice.slot(), actual.copyWithCount(actual.getCount() - choice.count()));
                if (plan.plate() != null) CraneStopBlock.received(level, plan.plate());
                return;
            }
        }
        if (col != 0 && status != Status.OFFLINE) {
            lastSource = col;
            move(travel.cancel(), now, 0);
        }
    }

    private void drop(ServerLevel level, long now) {
        var beam = worldPosition.relative(direction(), travel.span());
        var sign = beam.above();
        if (CraneStopBlock.depth(level.getBlockState(sign)) != chain.delivery()) {
            status = Status.STATION_CHANGED;
            return;
        }
        var position = beam.below(chain.delivery());
        var end = store(level, position, Status.NO_DESTINATION);
        if (end == null) return;
        // A sign is a destination, not permission to reroute a moving hoist.
        // If someone edits a card or stocks the bay by hand, hold the entire
        // load in the tongs until that *same column* can accept the order.
        CraneStopEntity stop = null;
        var state = level.getBlockState(sign);
        if (collects(state)) {
            status = Status.STATION_CHANGED;
            return;
        }
        if (state.getBlock() instanceof CraneStopBlock) {
            if (!(TransportBlockEntity.present(level, sign) instanceof CraneStopEntity marker)
                    || !level.isAreaLoaded(sign, 1)) {
                status = Status.OFFLINE;
                return;
            }
            if (marker.item() != null) stop = marker;
        }
        Item article = ordered ? CraneManifest.article(cargo) : CraneManifest.direct(cargo);
        if (article == null) {
            status = Status.UNKNOWN;
            return;
        }
        if (ordered != (stop != null) || stop != null && stop.item() != article) {
            status = Status.STATION_CHANGED;
            return;
        }
        if (stop != null) {
            if (level.hasNeighborSignal(sign)) {
                status = Status.STATION_HELD;
                return;
            }
            if (stop.missing(end, article) < CraneManifest.units(cargo)) {
                status = Status.STOCKED;
                return;
            }
        }
        int slot = FreightBay.landing(end, cargo);
        if (slot < 0) {
            status = Status.FULL;
            return;
        }
        var toPlace = cargo.copyWithCount(cargo.getCount() + end.getItem(slot).getCount());
        int berth = travel.span();
        cargo = ItemStack.EMPTY;
        advance(travel.advance(), now);
        end.setItem(slot, toPlace);
        CraneIndexerBlock.received(level, this, berth);
        if (stop != null) CraneStopBlock.received(level, stop);
    }

    private void advance(OverheadTravel step, long now) {
        move(step, now, travel.nextCost());
    }

    private void move(OverheadTravel step, long now, int debit) {
        creditJ -= debit;
        travel = step;
        chain = atHome() ? HoistChain.STANDARD : chain.first();
        if (atHome()) {
            ordered = false;
            runway = 0;
        }
        started = now;
        status = atHome() ? Status.READY : Status.MOVING;
    }

    private boolean pay(ServerLevel level, int cost) {
        if (creditJ < cost) {
            creditJ += PowerCableBlock.transfer(level, worldPosition, null, cost - creditJ, cost, true);
            if (creditJ < cost) {
                status = Status.WAIT_POWER;
                return false;
            }
        }
        return true;
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server && !cargo.isEmpty()) {
            var parcel = cargo;
            cargo = ItemStack.EMPTY;
            // No forced destination chunk load, even if the end was just cut.
            Block.popResource(server, pos, parcel);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putString("phase", travel.phase().name());
        output.putInt("step", travel.column());
        output.putInt("span", travel.span());
        if (travel.origin() != 0) output.putInt("pickup_at", travel.origin());
        if (lastSource >= 0) output.putInt("last_pickup", lastSource);
        if (!chain.equals(HoistChain.STANDARD)) {
            output.putInt("load_depth", chain.pickup());
            output.putInt("unload_depth", chain.delivery());
            output.putInt("hoist_step", chain.index());
        }
        output.putInt("runway", runway);
        output.putBoolean("ordered", ordered);
        output.putLong("start", started);
        output.putInt("credit_j", creditJ);
        output.putInt("limit", limit);
        output.putString("state", status.name());
        if (filter != null) output.store("filter", Identifier.CODEC, filter);
        output.store("parcel", ItemStack.OPTIONAL_CODEC, cargo);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        cargo = input.read("parcel", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        limit = Math.clamp(input.getIntOr("limit", DEFAULT_LOT), 1, 64);
        filter = input.read("filter", Identifier.CODEC.orElse(Identifier.withDefaultNamespace("air"))).orElse(null);
        creditJ = Math.clamp(input.getIntOr("credit_j", 0), 0, OverheadTravel.FULL_J);
        started = input.getLongOr("start", -1);
        try {
            var phase = Phase.valueOf(input.getStringOr("phase", "HOME"));
            travel = new OverheadTravel(phase, input.getIntOr("step", 0), input.getIntOr("span", 0),
                    input.getIntOr("pickup_at", 0));
            chain = new HoistChain(input.getIntOr("load_depth", HoistChain.SHALLOW),
                    input.getIntOr("unload_depth", HoistChain.SHALLOW), input.getIntOr("hoist_step", 0));
            if (!chain.valid(travel)) throw new IllegalArgumentException("bad winding");
            lastSource = Math.clamp(input.getIntOr("last_pickup", -1), -1, OverheadTravel.MAX_SPAN - 1);
            // Older saves only carried span, which was always the full runway.
            runway = Math.clamp(input.getIntOr("runway", travel.span()), travel.span(), OverheadTravel.MAX_SPAN);
            ordered = input.getBooleanOr("ordered", false);
            status = Status.valueOf(input.getStringOr("state", "READY"));
        } catch (IllegalArgumentException badPosition) {
            travel = OverheadTravel.HOME;
            chain = HoistChain.STANDARD;
            status = Status.UNKNOWN;
        }
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        return saveCustomOnly(registries);
    }
}
