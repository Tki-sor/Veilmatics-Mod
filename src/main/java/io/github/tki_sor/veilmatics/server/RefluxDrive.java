package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.Reflux;
import io.github.tki_sor.veilmatics.simulation.StrokeRotor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// Only the still owns a sump. There is no clean-water capability on this
/// chamber: untreated wash cannot be bottled, siphoned or counted as feed.
public final class RefluxDrive extends EnergyBuffer {
    private int pending;
    private PlantShape.@Nullable View seen;
    private int tiers;
    private @Nullable FlowLog flow;
    private RefluxStillBlock.Phase last = RefluxStillBlock.Phase.IDLE;
    private int turns, stroke, gauge;
    private long sampled;
    private @Nullable StrokeRotor rotor;

    public RefluxDrive(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    int tiers(PlantShape.View view) {
        if (seen == view) return tiers;
        seen = view;
        tiers = 0;
        if (!view.active()) return 0;
        var parts = view.parts();
        for (var p : parts) {
            int rise = 1;
            while (rise < Reflux.TIERS && parts.contains(p.above(rise))) ++rise;
            tiers = Math.max(tiers, rise);
            if (tiers == Reflux.TIERS) break;
        }
        return tiers;
    }

    public int pendingMb() { return pending; }

    void receive(ServerLevel level, int actual) {
        int before = pending;
        pending += actual;
        note(level, actual);
        setChanged();
        signal(level, before);
    }

    void deliver(ServerLevel level, int actual) {
        pending -= actual;
        note(level, -actual);
        store(joules() - actual * Reflux.J_PER_MB);
    }

    void signal(ServerLevel level, int before) {
        if (!isRemoved() && Reflux.comparator(before) != Reflux.comparator(pending))
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
    }

    private void note(ServerLevel level, int delta) {
        if (flow == null) flow = new FlowLog();
        flow.note(level.getGameTime(), delta);
    }

    int recent(long now, boolean intake) { return flow == null ? 0 : flow.recent(now, intake); }

    /// Collapse all the chamber receipts of this half-second into one visible
    /// sample. Stalled or idle towers don't keep sending the same reading.
    void publish(ServerLevel level, RefluxStillBlock.Phase phase, int actual) {
        if (actual == 0 && last == phase && gauge == pending) return;
        last = phase;
        gauge = pending;
        stroke = actual;
        turns = (turns + actual) % (2 * Reflux.STROKE_MB);
        sampled = level.getGameTime();
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    public RefluxStillBlock.Phase phase(long now) {
        return last == RefluxStillBlock.Phase.FLOW && (now < sampled || now - sampled >= PowerWindow.TICKS)
                ? RefluxStillBlock.Phase.IDLE : last;
    }

    public float angle(long now, float partialTick) {
        if (rotor == null) {
            if (stroke == 0) return turns / (2f * Reflux.STROKE_MB);
            rotor = new StrokeRotor();
        }
        return rotor.turns(turns, stroke, 2 * Reflux.STROKE_MB, PowerWindow.TICKS, sampled, now, partialTick);
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (pending > 0) out.putInt("wash_mb", pending);
        if (turns != 0) out.putInt("rotor", turns);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        pending = Math.clamp(in.getIntOr("wash_mb", 0), 0, Reflux.HOLD_MB);
        turns = Math.floorMod(in.getIntOr("rotor", 0), 2 * Reflux.STROKE_MB);
        last = RefluxStillBlock.Phase.at(in.getIntOr("stage", 0));
        stroke = Math.clamp(in.getIntOr("stroke", 0), 0, Reflux.STROKE_MB);
        sampled = in.getLongOr("through", 0L);
        seen = null;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("wash_mb", pending);
        tag.putInt("rotor", turns);
        tag.putInt("stage", last.ordinal());
        if (stroke > 0) {
            tag.putInt("stroke", stroke);
            tag.putLong("through", sampled);
        }
        return tag;
    }
}
