package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/// Work is energy already at a machine. Pauses, changed recipes and failed transfers
/// never give energy back to a generator or consume an input early.
enum GridWork {
    READY, RUNNING, LIMITED;

    static GridWork advance(ServerLevel level, BlockPos pos, BlockState state, int costJ, int cycleTicks) {
        return pulse(level, pos, state, costJ, costJ * PowerWindow.TICKS / cycleTicks);
    }

    /// A variable-width line invoices one window at its actual current width.
    /// The last window never prepays work on a second, possibly blocked, batch.
    static GridWork pulse(ServerLevel level, BlockPos pos, BlockState state, int costJ, int stepJ) {
        return pulse(level,pos,state,costJ,stepJ,0);
    }

    static GridWork pulse(ServerLevel level, BlockPos pos, BlockState state, int costJ, int stepJ, int jackets) {
        int stored = EnergyBuffer.storedJ(level, pos, state);
        if (stored >= costJ) return READY;
        if (level.getBlockState(pos) != state || !(level.getBlockEntity(pos) instanceof EnergyBuffer work)
                || work.isRemoved()) return LIMITED;
        int request = Math.min(costJ - stored, stepJ);
        int paid;
        if (jackets == 0) paid = PowerCableBlock.transfer(level,pos,null,request,stepJ,true);
        else {
            var bill = PowerCableBlock.dispatch(level,pos,null,request,stepJ,true);
            if (!bill.full()) BlastStoveBlock.drawAtJackets(level,pos,state,jackets,bill);
            paid = bill.finish();
        }
        if (paid <= 0 || work.isRemoved() || level.getBlockState(pos) != state) return LIMITED;
        work.store(stored + paid);
        if (stored + paid >= costJ) return READY;
        return paid == request ? RUNNING : LIMITED;
    }

    static boolean available(ServerLevel level, BlockPos pos, BlockState state, int costJ, int cycleTicks) {
        int remaining = costJ - EnergyBuffer.storedJ(level, pos, state);
        int stepJ = costJ * PowerWindow.TICKS / cycleTicks;
        return remaining <= 0 || PowerCircuit.actualW(level, pos) > 0
                || PowerCableBlock.transfer(level, pos, null, Math.min(remaining, stepJ), stepJ, false) > 0;
    }

    static void spend(ServerLevel level, BlockPos pos, BlockState state, int costJ) {
        if (level.getBlockState(pos).is(state.getBlock())
                && TransportBlockEntity.present(level, pos) instanceof EnergyBuffer work)
            work.store(Math.max(0, work.joules() - costJ));
    }
}
