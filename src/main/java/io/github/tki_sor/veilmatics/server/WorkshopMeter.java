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
        return read(level,pos,true);
    }

    /// A glance only needs the name of the current product, not power samples
    /// or a scan of the recent delivery ring. Both views use the same decision
    /// when an operator locks a new recipe while the prior batch is still warm.
    static Reading read(ServerLevel level, BlockPos pos, boolean meter) {
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null) return Reading.NONE;
        var block = state.getBlock();
        if (block instanceof SteamGeneratorBlock || block instanceof MoonCellGeneratorBlock
                || block instanceof RidgeTurbineBlock)
            return meter ? new Reading(0, PowerCircuit.actualW(level, pos), 0, 0, 0) : Reading.NONE;
        if (!(block instanceof ElectricWorkshopBlock workshop)) return Reading.NONE;
        long now = level.getGameTime();
        var buffer = TransportBlockEntity.present(level, pos);
        var history = buffer instanceof EnergyBuffer machine ? machine.output : null;
        int selected = workshop.lockedProductId(state);
        boolean current = history != null && history.sampleTicks(now) > 0
                && (selected == 0 || selected == history.itemId());
        if (!meter) {
            int itemId = current ? history.itemId() : selected;
            return itemId == 0 ? Reading.NONE : new Reading(itemId,-1,0,0,0);
        }
        int watts = PowerCircuit.actualW(level, pos);
        if (!current) return new Reading(selected, watts, 0, 0, 0);
        return new Reading(history.itemId(), history.wired() ? watts : -1, history.sampleTicks(now),
                history.items(now), history.batches(now));
    }
}
