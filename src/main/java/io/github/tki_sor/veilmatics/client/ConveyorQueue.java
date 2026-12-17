package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.ConveyorGeometry;
import io.github.tki_sor.veilmatics.server.ConveyorRoute;
import io.github.tki_sor.veilmatics.server.LotGateBlock;
import io.github.tki_sor.veilmatics.server.PairingDrumBlock;
import io.github.tki_sor.veilmatics.server.RollStandBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;

/// A queue follows its front parcel. A working press, clutch or roller
/// holding the front at its normal cadence is not a string of blocked exits.
final class ConveyorQueue {
    private static final byte FLOWING = -1, STOPPED = 1;
    private final Long2IntOpenHashMap index = new Long2IntOpenHashMap(ConveyorRoute.LIMIT);
    private final byte[] status = new byte[ConveyorRoute.LIMIT];
    private final boolean[] visible;
    private List<ConveyorRoute.Step> path = List.of();

    ConveyorQueue(boolean[] visible) {
        this.visible = visible;
        index.defaultReturnValue(-1);
    }

    void connect(List<ConveyorRoute.Step> path) {
        this.path = path;
        index.clear();
        for (int i = 0; i < path.size(); ++i) index.put(path.get(i).pos().asLong(), i);
        reset();
    }

    List<ConveyorRoute.Step> route() { return path; }

    void reset() {
        Arrays.fill(status, (byte) 0);
    }

    /// At most one visit per visible segment per sample. Mark before
    /// descending: a closed loop with every seat held stays stopped.
    boolean stopped(ClientLevel level, int i, TransportBlockEntity node, long now) {
        if (status[i] == 0) {
            var step = path.get(i);
            status[i] = STOPPED;
            if (!retained(level, step, node, now) || trailing(level, step, node, now)) status[i] = FLOWING;
        }
        return status[i] == STOPPED;
    }

    private boolean trailing(ClientLevel level, ConveyorRoute.Step step, TransportBlockEntity node, long now) {
        if (step.head() != null || !(node.getBlockState().getBlock() instanceof TransportBlock.Belt)) return false;
        var end = ConveyorGeometry.outlet(step.pos(), step.exit(), step.rise());
        boolean down = level.isEmptyBlock(end);
        if (down) end = end.below();
        int next = index.get(end.asLong());
        if (next < 0 || !visible[next] || !(level.getBlockEntity(end) instanceof TransportBlockEntity ahead)) return false;
        var state = ahead.getBlockState();
        return state.getBlock() instanceof TransportBlock.Belt && state.getValue(TransportBlock.OCCUPIED)
                && ConveyorGeometry.admits(state, step.exit(), down, false)
                && !stopped(level, next, ahead, now);
    }

    /// A stopped carrier need not be a missed delivery. Let a pickup finish
    /// its round trip and a billet clear the mill before marking an outlet.
    static boolean retained(ClientLevel level, ConveyorRoute.Step step, TransportBlockEntity node, long now) {
        int travel = node.travelTicks();
        if (!node.waitingForOutput(now - Math.max(TransportBlock.INTERVAL, travel))) return false;
        var pos = step.pos();
        var block = node.getBlockState().getBlock();
        if (block instanceof TransportBlock.Lift) return node.liftBlocked();
        if (step.head() != null && step.head().getBlock() instanceof io.github.tki_sor.veilmatics.server.CasingPressBlock)
            return level.getBlockEntity(pos.above()) instanceof io.github.tki_sor.veilmatics.server.CasingDie die && die.held(now);
        if (step.head() != null && step.head().getBlock() instanceof RollStandBlock)
            return level.getBlockEntity(pos.above()) instanceof RollStandBlock.Spindle spindle
                    && spindle.throat(now) == RollStandBlock.Spindle.Throat.HELD;
        if (step.splitter()) return ChunkView.loaded(level, pos, 2);
        var end = ConveyorGeometry.outlet(pos, step.exit(), step.rise());
        if (!ChunkView.loaded(level, end)) return false;
        if (block instanceof LotGateBlock) return node.ticket().open();
        if (block instanceof PairingDrumBlock || step.exit() == Direction.DOWN)
            return ChunkView.loaded(level, pos, step.exit() == Direction.DOWN ? 2 : 1) && !level.hasNeighborSignal(pos);
        if (block instanceof TransportBlock.Belt)
            return BeltContact.mouth(level, end, level.getBlockState(end), node,
                    now - node.receivedAt() - travel) == RunLight.BLOCKED;
        return true;
    }
}
