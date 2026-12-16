package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// A single travelling inventory. Never place a second copy at an endpoint or
/// create an item entity during normal operation. Empty frames never tick.
public final class BridgeCraneEntity extends BlockEntity {
    private static final String PREFIX = "status.veilmatics.crane.";
    private static final int DEFAULT_LOT = 16;
    private static final int NO_SLOT = -1;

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
    private boolean ordered;
    private long started = -1;
    private Status status = Status.READY;

    public BridgeCraneEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.BRIDGE_CRANE_ENTITY.get(), pos, state);
    }

    public OverheadTravel travel() { return travel; }
    public Status status() { return status; }
    public long started() { return started; }
    public ItemStack cargo() { return cargo.copy(); }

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

    private @Nullable Item selected() {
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

    private boolean atHome() { return travel.phase() == Phase.HOME; }

    int step(ServerLevel level) {
        long now = level.getGameTime();
        if (started > now) started = now;
        if (!atHome() && started >= 0 && now - started < OverheadTravel.PERIOD)
            return (int) (OverheadTravel.PERIOD - (now - started));
        var before = travel;
        var previous = status;
        int held = creditJ;
        run(level, now);
        if (before != travel || status != previous) changed(level, before.signal() != travel.signal());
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
            pickup(level, span, now);
        } else if (travel.phase() == Phase.LOWER) {
            drop(level, now);
        } else if (pay(level) && live(level)) {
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

    /// Accept a single production container, not an arbitrary machine. Never
    /// unpack a loot table, open a locked store or touch an unloaded chunk.
    private @Nullable Container store(ServerLevel level, BlockPos pos, Status missing) {
        if (!TransportBlockEntity.available(level, pos) || !ComparatorOutput.canNotify(level, pos)) {
            status = Status.OFFLINE;
            return null;
        }
        var state = level.getBlockState(pos);
        var target = TransportBlockEntity.present(level, pos);
        if (target instanceof BaseContainerBlockEntity box && target.getBlockState() == state
                && pos.equals(box.getBlockPos()) && box.getLevel() == level && !box.isLocked()) {
            if (box instanceof PalletRackEntity && state.is(ContentRegistry.PALLET_RACK.get())) return box;
            if (WorksCrateBlock.accepts(state) && TransportBlockEntity.storage(level, target) == box) return box;
        }
        status = missing;
        return null;
    }

    private record Pick(int slot, int count, int target, boolean posted) {}

    /// A signed column owns its product even when full or held by redstone.
    /// Try the next matching card, not the unlabelled end bin. On a plain line
    /// the claimed set is never allocated and the old slot-order policy applies.
    private @Nullable Pick plan(ServerLevel level, Container source, int span) {
        Item key = selected();
        HashSet<Item> claimed = null;
        Status waiting = Status.EMPTY;
        for (int i = 1; i <= span; i++) {
            var pos = worldPosition.relative(direction(), i);
            var above = pos.above();
            Item request = null;
            CraneStopEntity stop = null;
            if (level.getBlockState(above).getBlock() instanceof CraneStopBlock) {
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
            if (stop == null && i < span) continue;
            Container bin = null;
            int room = -1;
            for (int slot = 0; slot < source.getContainerSize(); slot++) {
                var unit = source.getItem(slot);
                Item article = CraneManifest.article(unit);
                if (article == null || key != null && key != article) continue;
                if (request != null ? article != request : claimed != null && claimed.contains(article)) continue;
                if (bin == null) {
                    if (stop != null && level.hasNeighborSignal(above)) {
                        if (waiting == Status.EMPTY) waiting = Status.STATION_HELD;
                        break;
                    }
                    bin = store(level, pos.below(2), Status.NO_DESTINATION);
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
                int space = capacity(bin, unit);
                if (space > 0) {
                    int n = Math.min(unit.getCount(), Math.min(space, limit));
                    return new Pick(slot, room < 0 ? n : Math.min(n, room), i, request != null);
                }
                if (waiting == Status.EMPTY) waiting = Status.FULL;
                // Loose stock may still stack into an otherwise full warehouse.
            }
        }
        status = waiting;
        return null;
    }

    private static int capacity(Container end, ItemStack sample) {
        int free = 0;
        for (int i = 0; i < end.getContainerSize(); i++) {
            var stored = end.getItem(i);
            if (stored.isEmpty() && end.canPlaceItem(i, sample)) return end.getMaxStackSize(sample);
            if (ItemStack.isSameItemSameComponents(stored, sample) && end.canPlaceItem(i, sample))
                free = Math.max(free, end.getMaxStackSize(sample) - stored.getCount());
        }
        return free;
    }

    /// A boiler can draw fuel from one of the stores while we request power.
    /// Re-read everything after paying; no cached stack or slot is a reservation.
    private void pickup(ServerLevel level, int span, long now) {
        var near = worldPosition.below(2);
        var source = store(level, near, Status.NO_SOURCE);
        if (source == null || plan(level, source, span) == null || !pay(level) || !live(level)) return;
        if (trace(level) != span || store(level, near, Status.NO_SOURCE) != source) return;
        var choice = plan(level, source, span);
        if (choice == null) return;
        var actual = source.getItem(choice.slot());
        cargo = actual.copyWithCount(choice.count());
        runway = span;
        ordered = choice.posted();
        advance(OverheadTravel.pick(choice.target()), now);
        // Copy ownership before any comparator callback. These vanilla barrels
        // commit their slot before they notify neighbours.
        source.setItem(choice.slot(), actual.copyWithCount(actual.getCount() - choice.count()));
    }

    private static int landing(Container destination, ItemStack parcel) {
        int free = NO_SLOT;
        for (int i = 0; i < destination.getContainerSize(); i++) {
            if (!destination.canPlaceItem(i, parcel)) continue;
            var current = destination.getItem(i);
            if (current.getCount() + parcel.getCount() > destination.getMaxStackSize(parcel)) continue;
            if (current.isEmpty()) {
                if (free == NO_SLOT) free = i;
            } else if (ItemStack.isSameItemSameComponents(parcel, current)) return i;
        }
        return free;
    }

    private void drop(ServerLevel level, long now) {
        var position = worldPosition.relative(direction(), travel.span()).below(2);
        var end = store(level, position, Status.NO_DESTINATION);
        if (end == null) return;
        // A sign is a destination, not permission to reroute a moving hoist.
        // If someone edits a card or stocks the bay by hand, hold the entire
        // load in the tongs until that *same column* can accept the order.
        var sign = position.above(3);
        CraneStopEntity stop = null;
        if (level.getBlockState(sign).getBlock() instanceof CraneStopBlock) {
            if (!(TransportBlockEntity.present(level, sign) instanceof CraneStopEntity marker)
                    || !level.isAreaLoaded(sign, 1)) {
                status = Status.OFFLINE;
                return;
            }
            if (marker.item() != null) stop = marker;
        }
        Item article = CraneManifest.article(cargo);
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
        int slot = landing(end, cargo);
        if (slot < 0) {
            status = Status.FULL;
            return;
        }
        var toPlace = cargo.copyWithCount(cargo.getCount() + end.getItem(slot).getCount());
        cargo = ItemStack.EMPTY;
        advance(travel.advance(), now);
        end.setItem(slot, toPlace);
        if (stop != null) CraneStopBlock.received(level, stop);
    }

    private void advance(OverheadTravel step, long now) {
        creditJ -= travel.nextCost();
        travel = step;
        if (atHome()) {
            ordered = false;
            runway = 0;
        }
        started = now;
        status = atHome() ? Status.READY : Status.MOVING;
    }

    private boolean pay(ServerLevel level) {
        int cost = travel.nextCost();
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
            travel = new OverheadTravel(phase, input.getIntOr("step", 0), input.getIntOr("span", 0));
            // Older saves only carried span, which was always the full runway.
            runway = Math.clamp(input.getIntOr("runway", travel.span()), travel.span(), OverheadTravel.MAX_SPAN);
            ordered = input.getBooleanOr("ordered", false);
            status = Status.valueOf(input.getStringOr("state", "READY"));
        } catch (IllegalArgumentException badPosition) {
            travel = OverheadTravel.HOME;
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
