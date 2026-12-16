package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.tki_sor.veilmatics.simulation.Playback;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// Four isolated horizontal outputs share an escapement. A rising edge on the
/// underside is admitted only at rest; neither inserting a roll nor restoring
/// a chunk is a start order. No block-entity ticker and no idle poll.
public final class TapeDeckEntity extends BlockEntity {
    private Playback tape = new Playback(TraceRoll.BLANK, Playback.NORMAL);
    private int cursor = -1;
    private int driven;
    private long next;
    private boolean primed, clock, queued, ringing;
    private int visualScale = Playback.NORMAL;
    private long start;

    public TapeDeckEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.TAPE_DRIVE.get(), pos, state);
    }

    Playback tape() { return tape; }
    boolean running() { return cursor >= 0; }
    public int outputs() { return driven; }
    public int scale() { return visualScale; }
    public long stroke() { return start; }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            cursor = -1;
            driven = 0;
            queued = primed = false;
            wake(server);
        }
    }

    private void wake(ServerLevel level) {
        level.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    void sense(ServerLevel level) {
        if (ringing || running()) return;
        BlockPos below = worldPosition.below();
        if (!level.isAreaLoaded(below, 1)) {
            primed = queued = false;
            return;
        }
        boolean high = level.hasSignal(below, Direction.DOWN);
        if (primed && !clock && high && !tape.empty()) {
            queued = true;
            wake(level);
        }
        primed = true;
        clock = high;
    }

    /// A fresh roll cannot inherit an edge or a live output from a previous run.
    boolean fit(ServerLevel server, Playback replacement, int green) {
        if (running() || ringing) return false;
        tape = replacement;
        visualScale = tape.scale();
        queued = primed = false;
        server.blockEntityChanged(worldPosition);
        publish(server, green, true);
        sense(server);
        return true;
    }

    private int anchor() { return getBlockState().getValue(TapeDeckBlock.GREEN); }

    boolean spin(ServerLevel level) {
        if (running() || ringing || tape.empty() || !level.isAreaLoaded(worldPosition, 2)) return false;
        queued = primed = false;
        start = level.getGameTime();
        cursor = 0;
        next = start + tape.dwell(0);
        publish(level, anchor(), true);
        wake(level);
        return true;
    }

    void brake(ServerLevel level) {
        if (ringing) return;
        cursor = -1;
        queued = primed = false;
        publish(level, anchor(), true);
        // Re-establish the resting input next tick, not halfway through
        // a neighbour cascade caused by releasing our own output relays.
        wake(level);
    }

    void advance(ServerLevel level) {
        if (!running()) {
            if (getBlockState().getValue(TapeDeckBlock.MODE) != mode()) {
                queued = primed = false;
                publish(level, anchor(), true);
            }
            if (!primed) sense(level);
            if (queued) {
                queued = false;
                spin(level);
            }
            return;
        }
        if (!level.isAreaLoaded(worldPosition, 2)) {
            brake(level);
            return;
        }
        long now = level.getGameTime();
        if (now >= next) {
            if (cursor + 1 == tape.length()) {
                brake(level);
                return;
            }
            cursor++;
            next = now + tape.dwell(cursor);
            publish(level, anchor(), false);
        }
        wake(level);
    }

    int remaining(long now) {
        if (!running()) return 0;
        return tape.ticks() - tape.at(cursor + 1) + Math.clamp(next - now, 0, tape.dwell(cursor));
    }

    private int mode() {
        return running() ? TapeDeckBlock.RUNNING : tape.empty() ? TapeDeckBlock.BARE : TapeDeckBlock.READY;
    }

    private void publish(ServerLevel server, int green, boolean changed) {
        var old = getBlockState();
        if (!(old.getBlock() instanceof TapeDeckBlock deck)) return;
        var state = old.setValue(TapeDeckBlock.GREEN, green & 3).setValue(TapeDeckBlock.MODE, mode());
        int before = driven;
        driven = tape.drive(cursor, green);
        int diff = before ^ driven;
        // After an active chunk reload, the old redstone values were deliberately
        // not restored. Re-read all four neighbours once to release stale relays.
        if (old.getValue(TapeDeckBlock.MODE) == TapeDeckBlock.RUNNING && !running() && before == 0)
            diff = 0xffff;
        ringing = true;
        try {
            if (state != old) {
                if (!server.setBlock(worldPosition, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) {
                    driven = before;
                    return;
                }
            } else if (changed || diff != 0) {
                server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
            }
            deck.changedContacts(server, worldPosition, diff);
        } finally {
            ringing = false;
        }
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (!tape.empty()) output.store("score", TraceRollItem.CODEC, tape.sheet());
        output.putInt("scale", tape.scale());
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        tape = new Playback(input.read("score", TraceRollItem.CODEC).orElse(TraceRoll.BLANK),
                input.getIntOr("scale", Playback.NORMAL));
        cursor = -1;
        queued = primed = false;
        visualScale = tape.scale();
        driven = input.getIntOr("contacts", 0) & 0xffff;
        start = input.getLongOr("stroke", 0L);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("contacts", driven);
        tag.putLong("stroke", start);
        tag.putInt("scale", visualScale);
        return tag;
    }
}
