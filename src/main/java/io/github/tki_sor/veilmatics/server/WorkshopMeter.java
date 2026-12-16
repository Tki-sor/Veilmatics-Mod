package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.MachineOutput;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;

/// Passive, server-side meter. Never inspect neighbouring containers or create
/// a block entity for a read. Power is the last half-second actually transferred;
/// output is the number of primary items committed in the observed interval.
public final class WorkshopMeter {
    private WorkshopMeter() {}

    /// A zero item means no known product. A negative wattage means no grid meter,
    /// not a measured idle machine. Neither reading is a nominal nameplate rate.
    public record Reading(int itemId, int watts, int sampleTicks, int items, int batches) {
        public static final Reading NONE = new Reading(0, -1, 0, 0, 0);
    }

    static void observe(EnergyBuffer machine, long tick, Item product, int units, boolean wired) {
        if (machine.isRemoved()) return;
        if (machine.output == null) machine.output = new MachineOutput();
        machine.output.observe(tick, Item.getId(product), units, wired);
    }

    public static Reading read(ServerLevel level, BlockPos pos) {
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null) return Reading.NONE;
        var block = state.getBlock();
        if (block instanceof SteamGeneratorBlock || block instanceof MoonCellGeneratorBlock
                || block instanceof RidgeTurbineBlock)
            return new Reading(0, PowerCircuit.actualW(level, pos), 0, 0, 0);
        if (!(block instanceof ElectricWorkshopBlock workshop)) return Reading.NONE;
        long now = level.getGameTime();
        var buffer = TransportBlockEntity.present(level, pos);
        var history = buffer instanceof EnergyBuffer machine ? machine.output : null;
        int selected = workshop.lockedProductId(state);
        int watts = PowerCircuit.actualW(level, pos);
        if (history == null || history.sampleTicks(now) == 0 || selected != 0 && selected != history.itemId())
            return new Reading(selected, watts, 0, 0, 0);
        return new Reading(history.itemId(), history.wired() ? watts : -1, history.sampleTicks(now),
                history.items(now), history.batches(now));
    }
}
