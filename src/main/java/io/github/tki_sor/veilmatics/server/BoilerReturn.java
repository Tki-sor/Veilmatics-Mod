package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.simulation.CondensingJacket.MAX_FINS;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.STEAM_MB;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// A bolt-on aftercooler for the direct generator. Each open cross-draft
/// rejects one eighth of a water charge. The other half at least vents: a
/// closed return is a saving, never an infinite source. A wet turbine uses
/// the existing exhaust stage instead; no charge pays both paths.
final class BoilerReturn {
    private static final String KEY = "status.veilmatics.fin_bank.";
    private BoilerReturn() {}

    private static int rating(ServerLevel level, BlockPos pos, Direction out) {
        Direction inward = out.getOpposite();
        int passages = 0;
        for (int n = 1; n <= MAX_FINS && passages < 4; n++) {
            BlockPos at = pos.relative(out, n);
            if (!PowerCableBlock.activePosition(level, at)
                    || !FinBankBlock.seated(PowerCableBlock.loaded(level, at), inward)) break;
            passages += FinBankBlock.ducts(level, at, inward);
        }
        return Math.min(4, passages) * (STEAM_MB / 8);
    }

    /// An ordinary single inlet remains an inlet. Sharing one machine face
    /// requires a second, direction-compatible bore on that very face.
    private static @Nullable FluidLine outlet(ServerLevel level, BlockPos pos, MachinePorts ports) {
        var side = ports.side(PRODUCT);
        var at = pos.relative(side);
        if (!PowerCableBlock.activePosition(level, at)) return null;
        int channel = 0;
        if (ports.side(WATER) == side) {
            var pair = LoomHydraulics.pair(level, at, side.getOpposite(), true);
            if (pair == null) return null;
            channel = pair.second();
        }
        var line = FluidLine.fromPump(level, at, side.getOpposite(), channel);
        // The bank supplying the factory can legitimately collect the return
        // through a second port. Only the boiler itself is an illegal sink.
        return line.exhausted() || line.hot() || line.feeds(pos) ? null : line;
    }

    /// Invoked exactly once after the initial fuel and water debit. A blocked
    /// line vents the difference; no stored credit to duplicate after a reload.
    static void settle(ServerLevel level, BlockPos pos, BlockState shell, ProcessBuffer machine) {
        var ports = MachinePorts.resolve(level, pos, shell);
        var fins = ports.side(COOLING);
        int available = rating(level, pos, fins);
        if (available <= 0 || Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return;
        var line = outlet(level, pos, ports);
        if (line == null || line.room() == 0) return;
        int returned = line.supply(available, null);
        if (returned <= 0 || machine.isRemoved() || TransportBlockEntity.present(level, pos) != machine) return;
        machine.condensed(level.getGameTime(), returned);
        var inward = fins.getOpposite();
        for (int i=1; i <= MAX_FINS; i++) {
            var at = pos.relative(fins, i);
            if (!FinBankBlock.seated(PowerCableBlock.loaded(level, at), inward)) break;
            FinBankBlock.warm(level, at);
        }
    }

    /// No global list and no idle ticker. A fin follows only its shared rod.
    private static @Nullable ProcessBuffer boiler(ServerLevel level, BlockPos at, Direction inward) {
        for (int i=1; i <= MAX_FINS; i++) {
            var pos = at.relative(inward, i);
            if (!PowerCableBlock.activePosition(level, pos)) break;
            var state = PowerCableBlock.loaded(level, pos);
            if (FinBankBlock.seated(state, inward)) continue;
            if (state == null || !(state.getBlock() instanceof SteamGeneratorBlock)
                    || MachinePorts.resolve(level, pos, state).side(COOLING) != inward.getOpposite()) break;
            return ProcessBuffer.get(level, pos, false);
        }
        return null;
    }

    static boolean cooling(ServerLevel level, BlockPos at, Direction inward) {
        var unit = boiler(level, at, inward);
        return unit != null && unit.condensate(level.getGameTime()) > 0;
    }

    static @Nullable Component status(ServerLevel level, BlockPos at, Direction inward) {
        var unit = boiler(level, at, inward);
        if (unit == null) return null;
        var pos = unit.getBlockPos();
        int capacity = rating(level, pos, inward.getOpposite());
        if (capacity == 0) return Component.translatable(KEY+"closed");
        int poured = unit.condensate(level.getGameTime());
        if (poured > 0) return Component.translatable(KEY+"returned", volume(poured));
        var ports = MachinePorts.resolve(level, pos, unit.getBlockState());
        var line = outlet(level, pos, ports);
        if (line == null || line.capacity() == 0) return Component.translatable(KEY+"missing_return");
        if (line.room() == 0) return Component.translatable(KEY+"full_return");
        return Component.translatable(KEY+"boiler", volume(capacity));
    }
}
