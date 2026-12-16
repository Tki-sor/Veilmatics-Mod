package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.FlowChart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// A small rolling register on one fitting. A redstone incident mechanically
/// arrests the drum. Only that sealed record persists; a live drum never
/// turns an unloaded interval into evidence of a stopped branch.
public final class FlowPlotter extends PipePickup {
    private final FlowChart.Drum run = new FlowChart.Drum();
    private final long[] ink = new long[FlowChart.PORTS * 2];
    private @Nullable FlowChart pinned;
    private boolean waiting, clutch;
    private int visual, lastInk;

    public FlowPlotter(BlockPos pos, BlockState state) {
        super(ContentRegistry.PLOT_DRUM.get(), pos, state);
    }

    @Override void onMove() {
        run.reset();
        java.util.Arrays.fill(ink, Long.MIN_VALUE);
        waiting = clutch = false;
    }

    @Override void receive(ServerLevel server, Direction face, boolean outward, boolean hot, int mb) {
        if (pinned != null || mb <= 0) return;
        long tick = server.getGameTime();
        if (run.molten() != hot) java.util.Arrays.fill(ink, Long.MIN_VALUE);
        run.write(tick, face.ordinal(), outward, hot, mb);
        ink[face.ordinal() * 2 + (outward ? 1 : 0)] = tick + FlowChart.STEP;
        wake(server);
    }

    private void wake(ServerLevel server) {
        if (waiting) return;
        server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
        waiting = true;
    }

    void trigger(ServerLevel server) {
        // Delay the stop until after the entire current stroke, including
        // both sides of a tee, rather than tearing a transfer in half.
        if (pinned == null && server.hasNeighborSignal(worldPosition)) {
            clutch = true;
            wake(server);
        }
    }

    private void pin(ServerLevel server) {
        long now = server.getGameTime();
        if (pinned != null || run.teeth(now) == 0) return;
        seal(run.copy(now));
        onMove();
        server.blockEntityChanged(worldPosition);
    }

    private void seal(@Nullable FlowChart chart) {
        pinned = chart;
        lastInk = 0;
        if (chart == null) return;
        // Park each pen on the last direction seen on that face. The
        // clamped display has a raised orange tab and no running lights.
        for (int p = 0; p < FlowChart.PORTS; ++p) {
            for (int k = chart.teeth() - 1; k >= 0; --k) {
                int bits = (chart.mb(k, p, false) > 0 ? 1 : 0) | (chart.mb(k, p, true) > 0 ? 2 : 0);
                if (bits == 0) continue;
                lastInk |= bits << (p * 2);
                break;
            }
        }
    }

    @Override void tick(ServerLevel server, BlockState state) {
        waiting = false;
        int connected = options(server);
        if (pinned == null && !run.blank() && (clutch || connected == 0 || server.hasNeighborSignal(worldPosition)))
            pin(server);
        clutch = false;
        long now = server.getGameTime();
        boolean hot = pinned == null ? run.molten() : pinned.hot();
        int nibs = pinned == null ? 0 : lastInk;
        if (pinned == null) {
            for (int i = 0; i < ink.length; ++i) if (now < ink[i]) nibs |= 1 << i;
        }
        int next = nibs | connected << 12 | (hot ? 1 << 18 : 0)
                | (!run.blank() || pinned != null ? 1 << 19 : 0);
        boolean change = next != visual;
        visual = next;
        var target = state.setValue(FlowPlotterBlock.POWERED, pinned != null);
        if (target != state) server.setBlock(worldPosition, target, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        else if (change) server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        // Let the final nib fall, then go entirely dormant.
        if (nibs != 0 && pinned == null) {
            server.scheduleTick(worldPosition, state.getBlock(), 3);
            waiting = true;
        }
    }

    Component turn(ServerLevel server) {
        if (pinned != null) {
            if (server.hasNeighborSignal(worldPosition)) return FlowPlotterBlock.text("signal");
            seal(null);
            onMove();
            server.blockEntityChanged(worldPosition);
        } else pin(server);
        tick(server, getBlockState());
        return status(server);
    }

    @Nullable FlowChart snapshot(ServerLevel server) {
        if (pinned != null) return pinned;
        long tick = server.getGameTime();
        return run.teeth(tick) == 0 ? null : run.copy(tick);
    }

    Component status(ServerLevel server) {
        if (pinned != null) return FlowPlotterBlock.text("pinned", pinned.teeth(), medium(pinned.hot()));
        int width = run.teeth(server.getGameTime());
        if (width == 0) return FlowPlotterBlock.text(options(server) == 0 ? "none" : "blank");
        return FlowPlotterBlock.text("running", width, medium(run.molten()));
    }

    static Component medium(boolean hot) { return FlowVaneBlock.text(hot ? "hot" : "water"); }

    public int visual() { return visual; }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        int image = input.getIntOr("pen_state", -1);
        if (image >= 0) {
            visual = image;
            return;
        }
        seal(input.read("sealed_chart", FlowChartItem.CODEC).orElse(null));
        onMove();
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (pinned != null) output.store("sealed_chart", FlowChartItem.CODEC, pinned);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("pen_state", visual);
        return tag;
    }
}
