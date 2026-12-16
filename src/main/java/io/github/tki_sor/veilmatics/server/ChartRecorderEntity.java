package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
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
import org.jspecify.annotations.Nullable;

/// One bounded acquisition per request. Only changed levels use space;
/// the four pens are visible to neighbours, never the full chart.
public final class ChartRecorderEntity extends BlockEntity {
    private static final Direction[] PINS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final int SPACING = 4;
    private TraceRoll sheet = TraceRoll.BLANK;
    private TraceRoll.@Nullable Writer run;
    private long ink;

    public ChartRecorderEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.PEN_BANK.get(), pos, state);
    }

    public long pens() { return ink; }
    public boolean running() { return run != null; }
    boolean blank() { return run == null && sheet.blank(); }
    int changes() { return run == null ? sheet.changes() : run.changes(); }
    int elapsed(long now) { return run == null ? sheet.ticks() : run.elapsed(now); }
    TraceRoll copy(long now) { return run == null ? sheet : run.tear(now, TraceRoll.End.COPY); }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && mode() != getBlockState().getValue(ChartRecorderBlock.MODE))
            server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    /// A solid input can itself be powered through its far side. Never
    /// inspect across unloaded neighbours or silently turn them into zeroes.
    private int contacts(ServerLevel server) {
        if (!server.isAreaLoaded(worldPosition, 2)) return -1;
        int result = 0;
        for (int i = 0; i < PINS.length; i++) {
            var side = PINS[i];
            int value = server.getSignal(worldPosition.relative(side), side);
            result |= Math.clamp(value, 0, 15) << (4 * i);
        }
        return result;
    }

    boolean start(ServerLevel server) {
        if (run != null) return false;
        int levels = contacts(server);
        if (levels < 0) return false;
        run = new TraceRoll.Writer(server.getGameTime(), levels);
        sheet = TraceRoll.BLANK;
        server.blockEntityChanged(worldPosition);
        publish(server);
        return true;
    }

    private void seal(ServerLevel server, TraceRoll.End reason) {
        if (run == null) return;
        sheet = run.tear(server.getGameTime(), reason);
        run = null;
        server.blockEntityChanged(worldPosition);
        publish(server);
    }

    TraceRoll stop(ServerLevel server) {
        sample(server);
        seal(server, TraceRoll.End.STOP);
        return sheet;
    }

    void sample(ServerLevel server) {
        if (run == null) return;
        long now = server.getGameTime();
        if (run.overdue(now)) {
            seal(server, TraceRoll.End.LIMIT);
            return;
        }
        int next = contacts(server);
        if (next < 0) seal(server, TraceRoll.End.BREAK);
        else if (run.sample(now, next)) {
            server.blockEntityChanged(worldPosition);
            if (run.full()) seal(server, TraceRoll.End.FULL);
        }
    }

    void poll(ServerLevel server) {
        sample(server);
        publish(server);
    }

    private int mode() {
        if (run != null) return ChartRecorderBlock.INKING;
        return switch (sheet.end()) {
            case EMPTY -> ChartRecorderBlock.IDLE;
            case FULL, BREAK -> ChartRecorderBlock.CUT;
            default -> ChartRecorderBlock.DONE;
        };
    }

    private void publish(ServerLevel server) {
        long next = run == null ? sheet.tail() : run.tail();
        boolean moved = ink != next;
        ink = next;
        var old = getBlockState();
        var state = old.setValue(ChartRecorderBlock.MODE, mode());
        if (old != state) server.setBlock(worldPosition, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        else if (moved) server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        if (run != null) server.scheduleTick(worldPosition, state.getBlock(), SPACING);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        // Reloading may happen an arbitrary number of hours later. Keep the
        // observed portion and mark the cut rather than inventing a flat line.
        var frozen = run != null && level != null ? run.tear(level.getGameTime(), TraceRoll.End.BREAK) : sheet;
        if (!frozen.blank()) output.store("chart", TraceRollItem.CODEC, frozen);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        run = null;
        sheet = input.read("chart", TraceRollItem.CODEC).orElse(TraceRoll.BLANK);
        ink = input.getLongOr("ink", sheet.tail());
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putLong("ink", ink);
        return tag;
    }
}
