package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.DemandWatch;
import io.github.tki_sor.veilmatics.simulation.DemandTape;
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
    private long movement = Long.MIN_VALUE;
    private int previous;

    public DemandDial(BlockPos pos, BlockState state) {
        super(ContentRegistry.DEMAND_DIAL.get(), pos, state);
    }

    public DemandWatch watch() { return watch; }

    public float needle(long tick, float partial) {
        if (movement == Long.MIN_VALUE || movement > tick || tick - movement >= 5) return watch.watts();
        float t = Math.clamp((tick - movement + partial) / 5, 0, 1);
        return previous + (watch.watts() - previous) * t * t * (3 - 2 * t);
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
        int analog = watch.comparator();
        int held = watch.peak();
        int watts = core != null && PowerCableBlock.isConductor(core) ? PowerCircuit.actualW(level, below) : -1;
        if (spool == null && watts >= 0) spool = new DemandTape.Spool();
        if (spool != null) spool.take(level.getGameTime(), watch, watts);
        watch.sample(watts);
        var state = getBlockState();
        boolean edge = state.getValue(DemandWatchBlock.TRIPPED) != watch.shed();
        if (old == watch.face() && !edge) return;
        if (edge) {
            state = state.setValue(DemandWatchBlock.TRIPPED, watch.shed());
            level.setBlock(worldPosition, state, Block.UPDATE_ALL);
            if (isRemoved()) return;
            DemandWatchBlock.notifyLine(level, worldPosition, state);
            level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .26F, watch.shed() ? .62F : 1.05F);
        } else level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        if (isRemoved()) return;
        if (held != watch.peak()) setChanged();
        if (analog != watch.comparator()) ComparatorOutput.update(level, worldPosition, state.getBlock());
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
        return core != null && PowerCableBlock.isConductor(core)
                && spool != null && spool.available(level.getGameTime()) ? spool.cut() : null;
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
        output.putInt("peak", watch.peak());
        output.putInt("setting", watch.notch());
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        long panel = input.getLongOr("panel", -1);
        if (panel >= 0) {
            int old = watch.watts();
            watch.receive(panel);
            if (old != watch.watts()) {
                previous = old;
                movement = level == null ? Long.MIN_VALUE : level.getGameTime();
            }
        } else {
            watch.restore(input.getIntOr("setting", 3), input.getIntOr("peak", 0),
                    getBlockState().getValue(DemandWatchBlock.TRIPPED));
            movement = Long.MIN_VALUE;
        }
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putLong("panel", watch.face());
        return tag;
    }
}
