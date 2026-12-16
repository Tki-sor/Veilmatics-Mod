package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.BeatWatch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// Two visible terminals, a roller ratchet and a dashpot. No ticker and no
/// inventory probe. An active deadline test is a clock comparison; only
/// terminal changes, loading and expiry read the two input positions.
public final class GapWatchEntity extends BlockEntity {
    private BeatWatch watch = BeatWatch.FACTORY;
    private boolean primed, high, inhibited, refreshed;
    private int suspended = -1;

    public GapWatchEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.GAP_DRIVE.get(), pos, state);
    }

    public BeatWatch watch() { return watch; }

    @Override public void onLoad() {
        super.onLoad();
        primed = false;
        if (level instanceof ServerLevel server) wake(server, 1);
    }

    private void wake(ServerLevel server, int delay) {
        server.scheduleTick(worldPosition, getBlockState().getBlock(), delay);
    }

    void set(ServerLevel server, BeatWatch next) {
        suspended = -1;
        change(server, next);
        sample(server);
    }

    private void change(ServerLevel server, BeatWatch update) {
        if (watch == update) return;
        watch = update;
        refreshed = true;
        server.blockEntityChanged(worldPosition);
    }

    /// A disconnected clock must not report the absence of a chunk as
    /// a stopped factory. A high pin on reconnect is not a new delivery.
    private void contacts(ServerLevel server) {
        var front = getBlockState().getValue(GapWatchBlock.FACING);
        var source = worldPosition.relative(front);
        var hold = worldPosition.relative(front.getOpposite());
        long now = server.getGameTime();
        if (!server.isAreaLoaded(source, 1) || !server.isAreaLoaded(hold, 1)) {
            if (primed && watch.armed()) suspended = Math.min(watch.limit() + 1, watch.elapsed(now));
            if (watch.learning()) change(server, watch.park());
            primed = false;
            return;
        }
        if (suspended >= 0) {
            change(server, BeatWatch.restore(watch.limit(), false, 0, Math.max(0, now - suspended)));
            suspended = -1;
        }
        inhibited = server.hasSignal(hold, front.getOpposite());
        boolean in = server.hasSignal(source, front);
        if (inhibited) change(server, watch.park());
        else if (primed && !high && in) change(server, watch.trip(now));
        high = in;
        primed = true;
    }

    int phase(long tick) {
        if (!primed || inhibited) return GapWatchBlock.HELD;
        if (watch.learning()) return GapWatchBlock.LEARN + watch.samples();
        if (!watch.armed()) return GapWatchBlock.READY;
        return watch.missed(tick) ? GapWatchBlock.LATE : GapWatchBlock.WATCH;
    }

    void sample(ServerLevel server) {
        contacts(server);
        publish(server, false);
    }

    void tick(ServerLevel server) {
        if (!primed || watch.missed(server.getGameTime())) contacts(server);
        publish(server, true);
    }

    private void publish(ServerLevel server, boolean tick) {
        long now = server.getGameTime();
        int phase = phase(now);
        var state = getBlockState();
        int previous = state.getValue(GapWatchBlock.PHASE);
        if (!tick && (phase == GapWatchBlock.LATE) != (previous == GapWatchBlock.LATE)) {
            wake(server, 1);
            return;
        }
        if (phase != previous) {
            ((GapWatchBlock) state.getBlock()).move(server, worldPosition, state, phase);
        } else if (refreshed) server.sendBlockUpdated(worldPosition, state, state, 2);
        refreshed = false;
        // The old deadline may be superseded by a manual adjustment. Bounding the
        // check interval by the smallest legal timeout also covers that case.
        if (phase == GapWatchBlock.WATCH) wake(server, watch.delay(now));
        else if (!primed) wake(server, BeatWatch.MIN);
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("limit", watch.limit());
        if (watch.learning()) out.putBoolean("learning", true);
        if (suspended >= 0) out.putInt("age", suspended);
        else if (watch.armed() && level != null)
            out.putInt("age", Math.min(watch.limit() + 1, watch.elapsed(level.getGameTime())));
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        watch = BeatWatch.restore(input.getIntOr("limit", BeatWatch.FACTORY.limit()),
                input.getBooleanOr("learning", false), 0, input.getLongOr("wound", -1));
        suspended = watch.learning() ? -1 : Math.clamp(input.getIntOr("age", -1), -1, watch.limit() + 1);
        primed = false;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /// One clock stamp per actual edge. No per-frame position or replicated counter.
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("limit", watch.limit());
        tag.putLong("wound", watch.last());
        return tag;
    }
}
