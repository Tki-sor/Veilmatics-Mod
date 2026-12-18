package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.DemandWatch;
import io.github.tki_sor.veilmatics.simulation.DemandTape;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// Split-core pickup. Sample only installed dials, after *all* transfers
/// for the tenth tick. Sampling from a scheduled block tick would alias
/// every machine with the same phase and miss entire payments.
public final class DemandDial extends BlockEntity {
    private static final Map<ServerLevel, Long2ObjectOpenHashMap<Object>> MOUNTS = new WeakHashMap<>();
    private final Object mount = new Object();
    private final DemandWatch watch = new DemandWatch();
    private DemandTape.Spool spool;
    private boolean shaft;
    private int shaftWatts=-1;

    static boolean shaft(@org.jspecify.annotations.Nullable BlockState support) {
        return support != null && support.getBlock() instanceof RotaryParts.Bearing;
    }

    int shaftWatts() { return shaft ? shaftWatts : -1; }
    // A trace belongs to a physical kind of pickup, not just a matching capacity.
    private StoreKind traceKind = StoreKind.NONE;
    private enum StoreKind { NONE, ACCUMULATOR, CAPACITOR, YARD, BAY }
    private record Store(StoreKind kind, int held, int target) {}
    private static StoreKind kind(@org.jspecify.annotations.Nullable BlockState state) {
        if(state==null)return StoreKind.NONE;
        var b=state.getBlock();
        if(b instanceof SwitchyardBlock.Cell)return StoreKind.BAY;
        if(b instanceof SwitchyardBlock)return StoreKind.YARD;
        if(b instanceof CapacitorBankBlock)return StoreKind.CAPACITOR;
        if(b instanceof PowerAccumulatorBlock)return StoreKind.ACCUMULATOR;
        return StoreKind.NONE;
    }
    private static Store sampleStorage(ServerLevel l, BlockPos p, BlockState s) {
        return switch(kind(s)){
            case ACCUMULATOR -> {var a=PowerAccumulatorBlock.reserve(l,p,s);yield new Store(StoreKind.ACCUMULATOR,a.held(),a.partial()?0:a.goal());}
            case CAPACITOR -> new Store(StoreKind.CAPACITOR,s.getValue(CapacitorBankBlock.CHARGE)*Electrical.STORAGE_STEP_J,Electrical.ACCUMULATOR_J);
            case BAY -> TransportBlockEntity.present(l,p) instanceof EnergyBuffer b && !b.isRemoved()
                    ? new Store(StoreKind.BAY,b.joules(),Switchyard.CELL_J):new Store(StoreKind.BAY,0,0);
            case YARD -> {var r=Switchyard.rack(l,p);int held=r==null?-1:Switchyard.chargeForGauge(l,r);
                yield r==null||held<0?new Store(StoreKind.YARD,0,0):new Store(StoreKind.YARD,held,r.cells().size()*Switchyard.CELL_J);}
            default -> new Store(StoreKind.NONE,0,0);
        };
    }
    private long movement = Long.MIN_VALUE;
    private int previous;

    public DemandDial(BlockPos pos, BlockState state) {
        super(ContentRegistry.DEMAND_DIAL.get(), pos, state);
    }

    public DemandWatch watch() { return watch; }

    /// Stable local identity: inserting a second, closer wire must not steal
    /// the pickup. If a wire is removed, wait for an explicit new choice.
    private int contact;
    public int contact() { return contact; }

    public @org.jspecify.annotations.Nullable LoomPart pickup() {
        if (level == null || contact <= 0) return null;
        var part = Conduits.find(level, worldPosition.below(), contact);
        return part != null && part.kind() == LoomPart.Kind.CABLE ? part : null;
    }

    boolean connected(BlockState support) {
        return PowerCableBlock.isConductor(support) || Conduits.is(support) && pickup() != null;
    }

    private static int rank(LoomPart p) {
        return (13 - p.y()) * 256 + p.z() * 16 + p.x();
    }

    private int next(ServerLevel server) {
        var parts = Conduits.at(server, worldPosition.below());
        var pinned = contact == 0 ? null : Conduits.find(parts, contact);
        int after = pinned != null && pinned.kind() == LoomPart.Kind.CABLE ? rank(pinned) : -1;
        int choice = 0, best = Integer.MAX_VALUE;
        for (int i = 0; i < parts.size(); i++) {
            var p = parts.get(i);
            if (p.kind() != LoomPart.Kind.CABLE) continue;
            int key = rank(p);
            if (key <= after) key += 4096;
            if (key < best) {
                best = key;
                choice = p.id();
            }
        }
        return choice;
    }

    void nextCable(ServerLevel server) {
        int id = next(server);
        if (id == 0 || id == contact) return;
        contact = id;
        spool = null;
        watch.restore(watch.notch(), 0, false);
        var state = getBlockState();
        if (state.getValue(DemandWatchBlock.TRIPPED)) {
            state = state.setValue(DemandWatchBlock.TRIPPED, false);
            server.setBlock(worldPosition, state, Block.UPDATE_ALL);
            if (isRemoved()) return;
            DemandWatchBlock.notifyLine(server, worldPosition, state);
        }
        if (isRemoved()) return;
        ComparatorOutput.update(server, worldPosition, state.getBlock());
        if (!isRemoved()) publish(server, true);
    }

    /// Blueprints retain only the physical clamp, never a paid sample or an alarm.
    void orient(int id) {
        contact = Math.max(0, id);
        setChanged();
    }

    public float needle(long tick, float partial) {
        if (movement == Long.MIN_VALUE || movement > tick || tick - movement >= 5) return watch.reading();
        float t = Math.clamp((tick - movement + partial) / 5, 0, 1);
        return previous + (watch.reading() - previous) * t * t * (3 - 2 * t);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            MOUNTS.computeIfAbsent(server, ignored -> new Long2ObjectOpenHashMap<>())
                    .put(worldPosition.asLong(), mount);
        }
    }

    @Override public void onChunkUnloaded() {
        detach();
        super.onChunkUnloaded();
    }

    @Override public void setRemoved() {
        detach();
        super.setRemoved();
    }

    private void detach() {
        spool = null;
        if (!(level instanceof ServerLevel server)) return;
        var clips = MOUNTS.get(server);
        if (clips != null && clips.remove(worldPosition.asLong(), mount) && clips.isEmpty()) MOUNTS.remove(server);
    }

    static void sampleAll(ServerLevel level) {
        var clips = MOUNTS.get(level);
        if (clips == null) return;
        // A powered piston may move another mount during its neighbour update.
        for (long key : clips.keySet().toLongArray()) {
            var pos = BlockPos.of(key);
            if (PowerCableBlock.activePosition(level, pos) && level.isAreaLoaded(pos, 2)
                    && TransportBlockEntity.present(level, pos) instanceof DemandDial dial
                    && !dial.isRemoved() && clips.get(key) == dial.mount) dial.read(level);
        }
    }

    private void read(ServerLevel level) {
        var below = worldPosition.below();
        var core = PowerCableBlock.loaded(level, below);
        long old = watch.face();
        int former = contact;
        int analog = watch.comparator();
        int held = watch.peak();
        boolean reserve = watch.reserve();
        boolean mechanical = shaft(core), switched = mechanical != shaft;
        if (switched) {
            shaft = mechanical;
            shaftWatts = -1;
            contact = 0;
            spool = null;
            traceKind = StoreKind.NONE;
            watch.restore(watch.notch(), 0, false);
        }
        if (contact > 0 && core != null && (mechanical || storage(core) || PowerCableBlock.isConductor(core))) {
            contact = 0;
            spool = null;
            watch.restore(watch.notch(), 0, false);
        }
        if (mechanical) {
            var drive = RotaryMachine.at(level, below);
            shaftWatts = drive == null ? -1 : drive.recentShaftW(level.getGameTime());
            watch.sample(shaftWatts);
        } else if (storage(core)) {
            var sample=sampleStorage(level,below,core);
            if(sample.target()==0)spool=null;
            else {
                if(spool==null||traceKind!=sample.kind())spool=new DemandTape.Spool();
                traceKind=sample.kind();
                spool.take(level.getGameTime(),watch,sample.held(),sample.target());
            }
            watch.sampleReserve(sample.held(),sample.target());
        } else {
            if (contact == 0 && core != null && Conduits.is(core)) {
                contact = next(level);
                if (contact > 0) {
                    spool = null;
                    watch.restore(watch.notch(), 0, false);
                }
            }
            int watts = core != null && connected(core) ? PowerCircuit.laneW(level, below, contact) : -1;
            if (reserve) watch.restore(watch.notch(), 0, false);
            if (spool == null && watts >= 0) spool = new DemandTape.Spool();
            if (spool != null) spool.take(level.getGameTime(), watch, watts);
            watch.sample(watts);
        }
        var state = getBlockState();
        boolean edge = state.getValue(DemandWatchBlock.TRIPPED) != watch.shed();
        if (old == watch.face() && !edge && former == contact && !switched) return;
        if (edge) {
            state = state.setValue(DemandWatchBlock.TRIPPED, watch.shed());
            level.setBlock(worldPosition, state, Block.UPDATE_ALL);
            if (isRemoved()) return;
            DemandWatchBlock.notifyLine(level, worldPosition, state);
            level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .26F, watch.shed() ? .62F : 1.05F);
        } else level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        if (isRemoved()) return;
        if (switched || reserve != watch.reserve() || held != watch.peak() || former != contact) setChanged();
        if (analog != watch.comparator()) ComparatorOutput.update(level, worldPosition, state.getBlock());
    }

    public static boolean storage(@org.jspecify.annotations.Nullable BlockState core) {
        return kind(core) != StoreKind.NONE;
    }

    void tap(ServerLevel level, boolean reset) {
        if (reset) {
            watch.clearPeak();
            publish(level, true);
        } else setNotch(level, watch.notch() % 4 + 1);
    }

    void setNotch(ServerLevel level, int notch) {
        if (notch == watch.notch()) return;
        watch.setNotch(notch);
        if (spool != null) spool.clear();
        publish(level, false);
    }

    @org.jspecify.annotations.Nullable DemandTape print(ServerLevel level) {
        var core = PowerCableBlock.loaded(level, worldPosition.below());
        if (core == null || spool == null || !spool.available(level.getGameTime())) return null;
        if (!watch.reserve()) return connected(core) ? spool.cut() : null;
        if(!storage(core)||watch.incomplete()||traceKind!=kind(core))return null;
        var tape=spool.cut();
        // Do not hand out the previous scale in the same tick a rack is resized or severed.
        if(sampleStorage(level,worldPosition.below(),core).target()!=tape.goalJ())return null;
        return tape;
    }

    private void publish(ServerLevel level, boolean reset) {
        setChanged();
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .36F,
                reset ? .52F : .6F + .14F * watch.notch());
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (contact > 0) output.putInt("contact", contact);
        output.putInt("peak", watch.peak());
        output.putInt("setting", watch.notch());
        if (watch.reserve()) output.putBoolean("reserve", true);
        if (shaft) output.putBoolean("measured_shaft", true);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        int oldContact = contact;
        contact = Math.max(0, input.getIntOr("contact", 0));
        long panel = input.getLongOr("panel", -1);
        if (panel >= 0) {
            int old = watch.reading();
            boolean frozen = watch.incomplete(), reserve = watch.reserve();
            watch.receive(panel);
            if (oldContact != contact || frozen || watch.incomplete() || reserve != watch.reserve()) movement = Long.MIN_VALUE;
            else if (old != watch.reading()) {
                previous = old;
                movement = level == null ? Long.MIN_VALUE : level.getGameTime();
            }
        } else {
            shaft = input.getBooleanOr("measured_shaft", false);
            shaftWatts = -1;
            watch.restore(input.getIntOr("setting", 3), input.getIntOr("peak", 0),
                    getBlockState().getValue(DemandWatchBlock.TRIPPED), input.getBooleanOr("reserve", false));
            movement = Long.MIN_VALUE;
        }
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        if (contact > 0) tag.putInt("contact", contact);
        tag.putLong("panel", watch.face());
        return tag;
    }
}
