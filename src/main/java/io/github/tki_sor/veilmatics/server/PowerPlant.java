package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/// An additional local source on the common 200 V bus. The normal outlet
/// is HORIZONTAL_FACING. A player's POWER_OUT binding always takes precedence.
/// Half-second limits and route accounting stay inside the grid dispatcher.
public interface PowerPlant {
    int ratedW();

    default int installedW(ServerLevel level, BlockPos pos, BlockState state) { return ratedW(); }

    default int installedCeilingJ(ServerLevel level, BlockPos pos, BlockState state) {
        return Math.min(ceilingJ(), Math.clamp((long)installedW(level,pos,state) * PowerWindow.TICKS / Electrical.TICKS_PER_SECOND, 0, PowerWindow.LINE_J));
    }

    default Direction defaultOutlet(BlockState state) {
        return state.getValue(SteamGeneratorBlock.FACING);
    }

    default boolean canServe(ServerLevel level, BlockPos pos, BlockState state, Direction output) {
        return state.getBlock() == this && PowerCableBlock.activePosition(level, pos)
                && PowerCableBlock.loaded(level, pos) == state
                && PowerCableBlock.supplyPort(level, pos, state, output.getOpposite())
                && PowerDispatch.terminalOpen(level, pos);
    }

    /// Steam-only accumulator inlet, opt-in. A second accumulator, water
    /// pressure, thermal stacks, wind and lunar power must remain isolated.
    default boolean steamDriven() { return false; }

    /// Deliver no more than the request. An exact draw is all-or-nothing.
    /// In a preview, never create a block entity, spend fuel, move fluid,
    /// advance a mechanism or emit a signal.
    int generate(ServerLevel level, BlockPos pos, BlockState state, Direction output,
                 int joules, boolean exact, boolean commit);

    default int ceilingJ() {
        return Math.clamp((long) ratedW() * PowerWindow.TICKS / Electrical.TICKS_PER_SECOND, 0, PowerWindow.LINE_J);
    }

    /// Both tracing and production use the same physical contacts. A
    /// 4 kW head cannot be used as an instantaneous 8 kW motor starter.
    default int serve(ServerLevel level, BlockPos pos, BlockState state, Direction output,
                      int joules, boolean exact, boolean commit) {
        int amount = Math.min(joules, installedCeilingJ(level,pos,state));
        if (amount <= 0 || exact && amount != joules || !canServe(level, pos, state, output)) return 0;
        int delivered = generate(level, pos, state, output, amount, exact, commit);
        if (delivered < 0 || delivered > amount || exact && delivered > 0 && delivered != amount)
            throw new IllegalStateException("Invalid generator delivery: " + delivered + "/" + amount);
        return delivered;
    }
}
