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
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// One physical carrier per terminal. The encoded rail path is captured at
/// launch: removing a beam stops a paid-for parcel rather than teleporting it.
public final class AssemblyOutfeedEntity extends BlockEntity {
    public static final int TRAVEL = 7, LATCH = 4, LOWER = 5;
    private static final String KEY = "status.veilmatics.assembly_outfeed.";
    private ItemStack cargo = ItemStack.EMPTY;
    private Item icon = Items.AIR;
    private long path, since;
    private int steps;
    private boolean rolling, fetching, labeledOnly, beltDrop;

    public AssemblyOutfeedEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.ASSEMBLY_SHUTTLE.get(), pos, state);
    }

    record Quote(AssemblyOutfeedEntity head, long route, int capacity, boolean belt) {}
    record Address(BlockPos head, PalletRackEntity rack, int committed) {}
    /// A written order may name a warehouse by its real brass label. Never
    /// guess between two identical addresses or include somebody's locked stock.
    static @Nullable Address address(ServerLevel level, JigTableEntity jig, Item item) {
        var reach = reach(level,jig,false);
        if (reach == null) return null;
        Address match = null;
        for (var pos : reach.outlets().keySet()) {
            if (!(FreightBay.find(level,pos.below()) instanceof PalletRackEntity shelf)
                    || shelf.tag()!=item || !(level.getBlockEntity(pos) instanceof AssemblyOutfeedEntity head)) continue;
            if (match != null) return null;
            int committed = head.cargo.is(item) && head.cargo.isComponentsPatchEmpty() ? head.cargo.getCount() : 0;
            match = new Address(pos, shelf, committed);
        }
        return match;
    }

    private static @Nullable KitReach reach(ServerLevel level, JigTableEntity jig, boolean running) {
        var table = LocatorTableEntity.aheadOf(level, jig);
        if (table == null) return null;
        var bridge = table.getBlockPos().above();
        var rail = PowerCableBlock.loaded(level, bridge);
        if (rail == null || running && level.hasNeighborSignal(bridge)) return null;
        return table.track(level,rail);
    }
    static @Nullable Quote find(ServerLevel level, JigTableEntity jig, ItemStack product) {
        return find(level,jig,product,null);
    }
    static @Nullable Quote find(ServerLevel level, JigTableEntity jig, ItemStack product, @Nullable BlockPos address) {
        var reach = reach(level,jig,true);
        if (reach == null) return null;
        Quote general = null;
        for (var e : reach.outlets().entrySet()) {
            var pos = e.getKey();
            if (address!=null && !address.equals(pos)) continue;
            if (!level.isAreaLoaded(pos, 1) || !(level.getBlockEntity(pos) instanceof AssemblyOutfeedEntity head)
                    || !head.cargo.isEmpty() || level.hasNeighborSignal(pos)) continue;
            var crate = FreightBay.find(level, pos.below());
            if (address!=null && (!(crate instanceof PalletRackEntity rack) || rack.tag()!=product.getItem())) continue;
            boolean belt = crate==null && address==null && head.beltReady(level,product);
            int room = belt ? product.getMaxStackSize() : crate==null ? 0 : FreightBay.capacity(crate,product);
            if (room == 0) continue;
            if (!clear(level, reach, e.getValue())) continue;
            var offer = new Quote(head,e.getValue(),room,belt);
            // A brass rack label is already the player's admission rule.
            // Give an explicitly matched product its own branch before
            // considering a nearer unlabelled catch-all, not another GUI.
            if (crate instanceof PalletRackEntity rack && rack.tag() != Items.AIR) return offer;
            if (general == null) general = offer;
        }
        return general;
    }

    /// Each head owns its own car. A car climbing out of a common throat
    /// releases the switch once its tail clears. A jammed branch beyond
    /// that switch cannot halt a neighbouring line. Only consult terminal
    /// entities of this cached, bounded assembly, never search the world.
    private static boolean clear(ServerLevel level, KitReach reach, long route) {
        if (reach.outlets().size() < 2) return true;
        for (var e : reach.outlets().entrySet()) {
            if (!(level.getBlockEntity(e.getKey()) instanceof AssemblyOutfeedEntity other) || other.stowed()) continue;
            // On a rebuilt network an outstanding dispatch still owns its
            // *old* route. Until it parks, don't grant a conflicting new path.
            if (other.fetching || other.path != e.getValue()
                    || other.steps <= shared(route, other.path)) return false;
        }
        return true;
    }

    static int shared(long a, long b) {
        int x = KitReach.length(a), y = KitReach.length(b), common = Math.min(x, y);
        long lhs = a >>> (3*(x-common)), rhs = b >>> (3*(y-common));
        return common - KitReach.length(lhs ^ rhs);
    }

    void launch(ServerLevel level, long route, ItemStack actual, boolean addressed, boolean belt) {
        cargo = actual;
        labeledOnly = addressed;
        beltDrop = belt;
        path = route;
        since = level.getGameTime();
        steps = length();
        fetching = true;
        rolling = true;
        park(level, false);
        setChanged();
        update(level);
        wake(level, TRAVEL);
    }

    /// Path digits are numbered from the gantry, least-significant at the outlet.
    public BlockPos waypoint(int index) {
        var cell = worldPosition;
        long digits = path;
        int n = KitReach.length(path);
        for (int i = n; i > Math.max(0, index); --i, digits >>>= 3) {
            int code = (int)(digits & 7);
            if (code < 1 || code > 6) break;
            cell = cell.relative(Direction.from3DDataValue(code - 1).getOpposite());
        }
        return cell;
    }
    public int length() { return KitReach.length(path); }
    public int steps() { return steps; }
    public Item icon() { return icon; }
    public record Pose(int segment, int next, float fraction) {}

    /// Once dispatched, the client already knows every bend. A rail joint
    /// needs no packet of its own: send only departures, interruptions and landings.
    public Pose pose(long now, float partial) {
        int end = fetching ? 0 : length(), delta = fetching ? -1 : 1;
        float elapsed = rolling ? Math.max(0, now - since + partial) : 0F;
        int whole = Math.min(Math.abs(end - steps), (int)(elapsed / TRAVEL));
        int segment = steps + delta*whole;
        int dt = segment == end ? fetching ? LATCH : LOWER : TRAVEL;
        return new Pose(segment, segment == end ? end : segment+delta,
                Math.clamp((elapsed-whole*TRAVEL) / dt, 0F, 1F));
    }
    public boolean fetching() { return fetching; }
    public boolean ontoBelt() { return beltDrop; }
    public boolean rolling() { return rolling; }
    boolean stowed() { return cargo.isEmpty(); }
    int aboard() { return cargo.getCount(); }

    private boolean connected(ServerLevel level) {
        var shape = KitTrussBlock.SHAPE.read(level, worldPosition);
        return shape.active() && waypoint(0).equals(shape.owner());
    }

    private boolean railAhead(ServerLevel level) {
        if (!connected(level) || level.hasNeighborSignal(worldPosition)) return false;
        int n = length();
        if (fetching && steps == 0) return true;
        if (!fetching && steps == n) {
            if (beltDrop) return beltReady(level,cargo);
            var box = FreightBay.find(level, worldPosition.below());
            return box != null && (!labeledOnly || box instanceof PalletRackEntity rack && rack.tag()==cargo.getItem())
                    && FreightBay.landing(box, cargo) >= 0;
        }
        int next = steps + (fetching ? -1 : 1);
        BlockPos a = waypoint(steps), b = waypoint(next);
        var from = PowerCableBlock.loaded(level, a);
        var to = PowerCableBlock.loaded(level, b);
        var side = Direction.from3DDataValue((int)((path >>> (3*(n-Math.min(steps,next)-1))) & 7) - 1);
        return from != null && to != null && !level.hasNeighborSignal(b)
                && KitTrussBlock.join(from, fetching ? side.getOpposite() : side, to);
    }

    void advance(ServerLevel level) {
        if (cargo.isEmpty()) return;
        if (!railAhead(level)) { waitAt(level); return; }
        int dt = dwell();
        long now = level.getGameTime();
        if (!rolling) {
            rolling = true;
            since = now;
            setChanged();
            update(level);
            wake(level, dt);
            return;
        }
        if (now - since < dt) {
            wake(level, Math.clamp(dt - (now - since), 1, dt));
            return;
        }
        if (fetching && steps == 0) {
            fetching = false;
            since = now;
            rolling = railAhead(level);
            setChanged();
            update(level);
            wake(level, rolling ? TRAVEL : 16);
            return;
        }
        if (fetching || steps < length()) {
            steps += fetching ? -1 : 1;
            since = now;
            rolling = railAhead(level);
            setChanged();
            if (!rolling) update(level);
            wake(level, rolling ? dwell() : 16);
            return;
        }
        if (beltDrop) {
            if (!(TransportBlockEntity.present(level,worldPosition.below()) instanceof TransportBlockEntity belt)
                    || !belt.fromDropHead(level,worldPosition,cargo,false)) { waitAt(level); return; }
            var one=cargo.split(1);
            if (!belt.fromDropHead(level,worldPosition,one,true)) {
                if (isRemoved()) Block.popResource(level,worldPosition,one);
                else if (cargo.isEmpty()) cargo=one;
                else cargo.grow(1);
                if (!isRemoved()) waitAt(level);
                return;
            }
            if (isRemoved()) return;
            if (!cargo.isEmpty()) {
                since=now; rolling=false; setChanged(); update(level); wake(level,LOWER);
                return;
            }
            finish(level); return;
        }
        var crate = FreightBay.find(level, worldPosition.below());
        int slot = crate == null ? -1 : FreightBay.landing(crate, cargo);
        if (slot < 0 || crate == null) { waitAt(level); return; }
        var merged = cargo.copyWithCount(cargo.getCount() + crate.getItem(slot).getCount());
        cargo = ItemStack.EMPTY;
        crate.setItem(slot, merged);
        crate.setChanged();
        if (!isRemoved()) finish(level);
    }
    private boolean beltReady(ServerLevel level, ItemStack parcel) {
        return getBlockState().getValue(AssemblyOutfeedBlock.BELT)
                && TransportBlockEntity.present(level,worldPosition.below()) instanceof TransportBlockEntity belt
                && belt.fromDropHead(level,worldPosition,parcel,false);
    }
    private void finish(ServerLevel level) {
        cargo=ItemStack.EMPTY; path=0; steps=0; rolling=fetching=beltDrop=labeledOnly=false;
        setChanged(); park(level,true); update(level);
    }
    private int dwell() {
        return fetching && steps == 0 ? LATCH : !fetching && steps == length() ? LOWER : TRAVEL;
    }
    private void park(ServerLevel level, boolean docked) {
        var state = getBlockState();
        if (state.getValue(AssemblyOutfeedBlock.AWAY) == docked)
            level.setBlock(worldPosition, state.setValue(AssemblyOutfeedBlock.AWAY,!docked), Block.UPDATE_CLIENTS);
    }
    private void waitAt(ServerLevel level) {
        if (rolling) {
            rolling = false;
            setChanged();
            update(level);
        }
        wake(level, 16);
    }
    private void wake(ServerLevel level, int dt) {
        level.scheduleTick(worldPosition, getBlockState().getBlock(), dt);
    }
    private void update(ServerLevel level) {
        var s = getBlockState();
        level.sendBlockUpdated(worldPosition, s, s, Block.UPDATE_CLIENTS);
    }
    Component read(ServerLevel level) {
        if (!cargo.isEmpty()) return Component.translatable(KEY + (rolling ? fetching ? "collecting" : "rolling" : "held"), cargo.getCount(), cargo.getHoverName());
        var shape = KitTrussBlock.SHAPE.read(level, worldPosition);
        if (!shape.active()) return KitReach.describe(level, shape);
        return Component.translatable(KEY + (getBlockState().getValue(AssemblyOutfeedBlock.BELT) ? "belt" : FreightBay.find(level, worldPosition.below()) == null ? "crate" : "ready"));
    }
    @Override public void preRemoveSideEffects(BlockPos p, BlockState s) {
        if (level instanceof ServerLevel server && !cargo.isEmpty()) {
            var paid = cargo;
            cargo = ItemStack.EMPTY;
            // On the empty trip the parts still sit on the gantry. If that
            // chunk unloaded, return them locally instead of loading a chunk.
            var physical = waypoint(fetching ? 0 : steps);
            Block.popResource(server, server.hasChunkAt(physical) ? physical : p, paid);
        }
        super.preRemoveSideEffects(p, s);
    }
    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && !cargo.isEmpty()) {
            park(server, false);
            since = server.getGameTime();
            wake(server, 1);
        }
    }
    @Override protected void saveAdditional(ValueOutput o) {
        super.saveAdditional(o);
        if (!cargo.isEmpty()) {
            o.store("parcel", ItemStack.OPTIONAL_CODEC, cargo);
            o.putBoolean("fetching", fetching);
            if (labeledOnly) o.putBoolean("labeled", true);
            if (beltDrop) o.putBoolean("belt_drop",true);
            o.putLong("rail", path);
            o.putInt("stop", steps);
        }
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider r) {
        var t = new CompoundTag();
        t.putBoolean("display", true);
        if (!cargo.isEmpty()) {
            t.putString("icon", BuiltInRegistries.ITEM.getKey(cargo.getItem()).toString());
            t.putBoolean("fetching", fetching);
            if (beltDrop) t.putBoolean("belt_drop",true);
            t.putLong("rail", path); t.putInt("stop", steps);
            t.putBoolean("move", rolling); t.putLong("since", since);
        }
        return t;
    }
    @Override protected void loadAdditional(ValueInput i) {
        super.loadAdditional(i);
        fetching = i.getBooleanOr("fetching", false);
        path = i.getLongOr("rail", 0);
        steps = Math.clamp(i.getIntOr("stop", 0), 0, length());
        if (i.getBooleanOr("display", false)) {
            beltDrop=i.getBooleanOr("belt_drop",false);
            icon = i.read("icon", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
            rolling = i.getBooleanOr("move", false);
            since = i.getLongOr("since", 0);
        } else {
            cargo = i.read("parcel", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
            labeledOnly = !cargo.isEmpty() && i.getBooleanOr("labeled", false);
            beltDrop = !labeledOnly && !cargo.isEmpty() && i.getBooleanOr("belt_drop",false);
            rolling = false;
        }
    }
}
