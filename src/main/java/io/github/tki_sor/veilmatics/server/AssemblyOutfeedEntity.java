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
    public static final int TRAVEL = 7, LOWER = 5;
    private static final String KEY = "status.veilmatics.assembly_outfeed.";
    private ItemStack cargo = ItemStack.EMPTY;
    private Item icon = Items.AIR;
    private long path, since;
    private int steps;
    private boolean rolling;

    public AssemblyOutfeedEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.ASSEMBLY_SHUTTLE.get(), pos, state);
    }

    record Quote(AssemblyOutfeedEntity head, long route, int capacity) {}
    static @Nullable Quote find(ServerLevel level, JigTableEntity jig, ItemStack product) {
        var table = LocatorTableEntity.aheadOf(level, jig);
        if (table == null) return null;
        var bridge = table.getBlockPos().above();
        var rail = PowerCableBlock.loaded(level, bridge);
        if (rail == null || level.hasNeighborSignal(bridge)) return null;
        var reach = table.track(level, rail);
        if (reach == null) return null;
        for (var e : reach.outlets().entrySet()) {
            var pos = e.getKey();
            if (!level.isAreaLoaded(pos, 1) || !(level.getBlockEntity(pos) instanceof AssemblyOutfeedEntity head)
                    || !head.cargo.isEmpty() || level.hasNeighborSignal(pos)) continue;
            var crate = FreightBay.find(level, pos.below());
            int room = crate == null ? 0 : FreightBay.capacity(crate, product);
            if (room > 0) return new Quote(head, e.getValue(), room);
        }
        return null;
    }

    void launch(ServerLevel level, long route, ItemStack actual) {
        cargo = actual;
        path = route;
        since = level.getGameTime();
        steps = 0;
        rolling = true;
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
    public float travel(long now, float partial) {
        return rolling ? Math.clamp((now - since + partial) / (steps == length() ? LOWER : TRAVEL), 0F, 1F) : 0F;
    }
    public boolean rolling() { return rolling; }
    boolean stowed() { return cargo.isEmpty(); }

    private boolean connected(ServerLevel level) {
        var shape = KitTrussBlock.SHAPE.read(level, worldPosition);
        return shape.active() && waypoint(0).equals(shape.owner());
    }

    private boolean railAhead(ServerLevel level) {
        if (!connected(level) || level.hasNeighborSignal(worldPosition)) return false;
        int n = length();
        if (steps == n) {
            var box = FreightBay.find(level, worldPosition.below());
            return box != null && FreightBay.landing(box, cargo) >= 0;
        }
        BlockPos a = waypoint(steps), b = waypoint(steps + 1);
        var from = PowerCableBlock.loaded(level, a);
        var to = PowerCableBlock.loaded(level, b);
        var side = Direction.from3DDataValue((int)((path >>> (3 * (n - steps - 1))) & 7) - 1);
        return from != null && to != null && KitTrussBlock.join(from, side, to);
    }

    void advance(ServerLevel level) {
        if (cargo.isEmpty()) return;
        if (!railAhead(level)) { waitAt(level); return; }
        int dt = steps == length() ? LOWER : TRAVEL;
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
        if (steps < length()) {
            ++steps;
            since = now;
            rolling = railAhead(level);
            setChanged();
            update(level);
            wake(level, rolling ? steps == length() ? LOWER : TRAVEL : 16);
            return;
        }
        var crate = FreightBay.find(level, worldPosition.below());
        int slot = crate == null ? -1 : FreightBay.landing(crate, cargo);
        if (slot < 0 || crate == null) { waitAt(level); return; }
        var merged = cargo.copyWithCount(cargo.getCount() + crate.getItem(slot).getCount());
        cargo = ItemStack.EMPTY;
        path = 0;
        steps = 0;
        rolling = false;
        setChanged();
        crate.setItem(slot, merged);
        crate.setChanged();
        if (!isRemoved()) update(level);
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
        if (!cargo.isEmpty()) return Component.translatable(KEY + (rolling ? "rolling" : "held"), cargo.getCount(), cargo.getHoverName());
        var shape = KitTrussBlock.SHAPE.read(level, worldPosition);
        if (!shape.active()) return KitReach.describe(level, shape);
        return Component.translatable(KEY + (FreightBay.find(level, worldPosition.below()) == null ? "crate" : "ready"));
    }
    @Override public void preRemoveSideEffects(BlockPos p, BlockState s) {
        if (level instanceof ServerLevel server && !cargo.isEmpty()) {
            var paid = cargo;
            cargo = ItemStack.EMPTY;
            // A dismantled terminal returns its parcel at the terminal, even if the
            // travelling sled's old chunk has unloaded.
            Block.popResource(server, p, paid);
        }
        super.preRemoveSideEffects(p, s);
    }
    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && !cargo.isEmpty()) {
            since = server.getGameTime();
            wake(server, 1);
        }
    }
    @Override protected void saveAdditional(ValueOutput o) {
        super.saveAdditional(o);
        if (!cargo.isEmpty()) {
            o.store("parcel", ItemStack.OPTIONAL_CODEC, cargo);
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
            t.putLong("rail", path); t.putInt("stop", steps);
            t.putBoolean("move", rolling); t.putLong("since", since);
        }
        return t;
    }
    @Override protected void loadAdditional(ValueInput i) {
        super.loadAdditional(i);
        path = i.getLongOr("rail", 0);
        steps = Math.clamp(i.getIntOr("stop", 0), 0, length());
        if (i.getBooleanOr("display", false)) {
            icon = i.read("icon", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
            rolling = i.getBooleanOr("move", false);
            since = i.getLongOr("since", 0);
        } else {
            cargo = i.read("parcel", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
            rolling = false;
        }
    }
}
