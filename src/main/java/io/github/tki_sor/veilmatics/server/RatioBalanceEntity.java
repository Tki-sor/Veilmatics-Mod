package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.PairLedger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// Sample at the source edge, commit brake changes at a tick boundary. A
/// directly wired pair of balances must never recurse through redstone.
public final class RatioBalanceEntity extends BlockEntity {
    private PairLedger ledger = PairLedger.EMPTY;
    private int phase, known, high, displayed = -1;
    private boolean dirty, placed;
    private Direction orientation;
    private float prior;
    private long stroke = Long.MIN_VALUE;

    public RatioBalanceEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.WEIGHBEAM.get(), pos, state);
    }

    public PairLedger ledger() { return ledger; }
    public boolean connected() { return known == 7; }
    public boolean parked() { return (high & 4) != 0; }

    public float beam(long now, float partial) {
        float target = (float) ledger.tilt();
        if (stroke == Long.MIN_VALUE || now - stroke >= 3 || now < stroke) return target;
        float f = Math.clamp((now - stroke + partial) / 3f, 0f, 1f);
        return prior + (target - prior) * f * (2f - f);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (!placed) {
            known = high = 0;
            orientation = null;
        }
        placed = false;
        if (level instanceof ServerLevel server) wake(server);
    }

    private void wake(ServerLevel server) {
        server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    private void change(ServerLevel server, PairLedger next) {
        if (next == ledger) return;
        ledger = next;
        dirty = true;
        server.blockEntityChanged(worldPosition);
    }

    boolean edit(ServerLevel server, int pan, int units) {
        if (ledger.owed() != 0 || phase > PairLedger.BEAT) return false;
        if (pan != 0 && !ledger.clear()) return false;
        change(server, pan == 0 ? ledger.reset() : ledger.set(pan == 1, units));
        wake(server);
        return true;
    }

    /// A neighbour may issue the first pulse before NeoForge's onLoad.
    void mount(ServerLevel server) {
        placed = true;
        readPins(server);
    }

    void sample(ServerLevel server) {
        if (readPins(server)) wake(server);
    }

    /// Nonexistent chunks are not edges. Keep counting the line still in
    /// sight, close both brakes, and require fresh transitions on reconnection.
    private boolean readPins(ServerLevel server) {
        Direction front = getBlockState().getValue(RatioBalanceBlock.FACING);
        boolean turned = front != orientation;
        int visible = 0, inputs = 0;
        for (int i = 0; i < 3; i++) {
            var side = i == 0 ? front.getCounterClockWise() : i == 1 ? front.getClockWise() : Direction.DOWN;
            var pos = worldPosition.relative(side);
            if (!server.isAreaLoaded(pos, 1)) continue;
            visible |= 1 << i;
            if (server.hasSignal(pos, side)) inputs |= 1 << i;
        }
        int rise = (turned ? 0 : known) & visible & inputs & ~high;
        boolean changed = turned || known != visible || ((inputs ^ high) & 4) != 0;
        known = visible;
        high = inputs;
        orientation = front;
        change(server, ledger.accept((rise & 1) != 0, (rise & 2) != 0));
        return changed || dirty;
    }

    void tick(ServerLevel server) {
        readPins(server);
        int before = phase;
        if (phase > 0) phase--;
        if (phase == 0 && ledger.owed() > 0) {
            change(server, ledger.strike());
            phase = 2 * PairLedger.BEAT;
        }
        if (before != phase && !dirty) server.blockEntityChanged(worldPosition);
        boolean pulse = phase > PairLedger.BEAT;
        int brakes = !connected() || parked() ? 3 : (ledger.brakeA() ? 1 : 0) | (ledger.brakeB() ? 2 : 0);
        var state = getBlockState();
        var next = state.setValue(RatioBalanceBlock.BRAKES, brakes).setValue(RatioBalanceBlock.PULSE, pulse);
        int progress = pulse ? 15 : ledger.progress();
        boolean changed = dirty;
        dirty = false;
        var source = (RatioBalanceBlock) state.getBlock();
        if (next != state) {
            server.setBlock(worldPosition, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            source.notifyPins(server, worldPosition, state, next);
        } else if (changed) server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        if (displayed != progress) {
            displayed = progress;
            ComparatorOutput.updateTransport(server, worldPosition, source);
        }
        if (phase > 0 || dirty) wake(server);
        else if (!connected()) server.scheduleTick(worldPosition, source, 8);
    }

    int progress() { return Math.max(0, displayed); }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("qa", ledger.quotaA());
        out.putInt("qb", ledger.quotaB());
        out.putLong("a", ledger.a());
        out.putLong("b", ledger.b());
        out.putLong("sets", ledger.sets());
        out.putLong("backlog", ledger.owed());
        out.putInt("phase", phase);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        if (level != null && level.isClientSide()) {
            long now = level.getGameTime();
            prior = beam(now, 0);
            stroke = now;
        }
        ledger = PairLedger.restore(in.getIntOr("qa", 1), in.getIntOr("qb", 1),
                in.getLongOr("a", 0), in.getLongOr("b", 0), in.getLongOr("sets", 0), in.getLongOr("backlog", 0));
        phase = Math.clamp(in.getIntOr("phase", 0), 0, 2 * PairLedger.BEAT);
        displayed = phase > PairLedger.BEAT ? 15 : ledger.progress();
        known = high = 0;
        orientation = null;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /// Only the two visible scales go to chunk watchers, not a running total
    /// or any source inventory. The stock of a braked pan may exceed its mark.
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("qa", ledger.quotaA());
        tag.putInt("qb", ledger.quotaB());
        tag.putLong("a", ledger.creditA());
        tag.putLong("b", ledger.creditB());
        return tag;
    }
}
