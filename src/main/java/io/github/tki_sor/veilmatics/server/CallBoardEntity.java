package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.FirstOut;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// The wires are sampled at neighbour notification time, including pulses
/// shorter than a scheduled tick. Lamp publication waits until the next
/// tick so a rack of call boards cannot build a recursive update chain.
public final class CallBoardEntity extends BlockEntity {
    private FirstOut calls = FirstOut.CLEAR;
    private boolean armed, bottom;

    public CallBoardEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.CALL_FRAME.get(), pos, state);
    }

    public FirstOut calls() { return calls; }

    @Override public void onLoad() {
        super.onLoad();
        armed = false;
        if (level instanceof ServerLevel server) wake(server, 1);
    }

    private void wake(ServerLevel server, int ticks) {
        server.scheduleTick(worldPosition, getBlockState().getBlock(), ticks);
    }

    boolean answer(ServerLevel server) {
        // Repeated packets cannot clear a call that has not even been shown.
        if (calls.call() == 0 || calls.call() != CallBoardBlock.first(getBlockState())) return false;
        save(server, calls.answer());
        return true;
    }

    private void save(ServerLevel server, FirstOut next) {
        if (next == calls) return;
        calls = next;
        server.blockEntityChanged(worldPosition);
        wake(server, 1);
    }

    boolean sample(ServerLevel server) {
        int visible = 0, high = 0, labels = 0;
        BlockPos reset = worldPosition.below();
        if (server.isAreaLoaded(reset, 1)) {
            boolean trigger = server.hasSignal(reset, Direction.DOWN);
            if (armed && !bottom && trigger) answer(server);
            armed = true;
            bottom = trigger;
        } else armed = false;

        for (int i = 0; i < FirstOut.LINES; i++) {
            var side = CallBoardBlock.direction(i);
            var pin = worldPosition.relative(side);
            if (!server.isAreaLoaded(pin, 1)) continue;
            visible |= 1 << i;
            if (!server.hasSignal(pin, side)) continue;
            high |= 1 << i;
            if (calls.shutter(i) != FirstOut.DARK) continue;
            var input = server.getBlockState(pin);
            if (input.getBlock() instanceof LineSemaphoreBlock && input.getValue(LineSemaphoreBlock.FACING) == side) {
                labels |= input.getValue(LineSemaphoreBlock.FLAG).signal() << (i * 4);
            } else if (input.getBlock() instanceof GapWatchBlock && input.getValue(GapWatchBlock.PHASE) == GapWatchBlock.LATE
                    && input.getValue(GapWatchBlock.FACING).getAxis() != side.getAxis()) {
                labels |= CallBoardBlock.MISSED << (i * 4);
            }
        }
        save(server, calls.sample(visible, high, labels));
        return visible == 15 && armed;
    }

    void tick(ServerLevel server) {
        if (!sample(server)) wake(server, 8);
        var previous = getBlockState();
        ((CallBoardBlock) previous.getBlock()).publish(server, worldPosition, previous, calls);
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("levels", calls.levels());
        out.putInt("queue", calls.queue());
        out.putInt("stamps", calls.stamps());
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        calls = FirstOut.restore(input.getIntOr("levels", 0), input.getIntOr("queue", 0),
                input.getIntOr("stamps", 0));
        armed = false;
    }
}
