package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.FactoryInspection.Row;
import io.github.tki_sor.veilmatics.server.BlastFoundryBlock;
import io.github.tki_sor.veilmatics.server.CharcoalKilnBlock;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import io.github.tki_sor.veilmatics.simulation.KilnCycle;
import io.github.tki_sor.veilmatics.simulation.PressureBank;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Read only the public lamp, glass and paid-work indicators of this block.
/// No recipe simulation, adjacent inventory query or inferred power rate.
final class HeatReadouts {
    private static final String DIAL = "factory.veilmatics.dial.";

    private HeatReadouts() {}

    static Row read(PortStencil type, BlockState state, ProcessBuffer vessel, boolean details, boolean waterShown) {
        int mode = vessel.mode();
        int program = vessel.recipe();
        if (type == PortStencil.DRUM) return drum(mode, program, vessel.accelerated(), details);
        var fault = vessel.faultPort();
        var head = FactoryInspection.reason(type, mode, fault, program);
        Component meter = null;
        if (type == PortStencil.SOLAR) {
            // Optics and exports are independent. A collecting tower need not have a live consumer.
            int optical = vessel.collectedW();
            if (mode == ProcessBuffer.RUNNING) head = Component.translatable(DIAL + "supplying");
            else if (mode == ProcessBuffer.IDLE && optical > 0) head = Component.translatable(DIAL + "collecting");
            if (details && optical > 0) meter = Component.translatable(DIAL + "optical", EngineeringUnits.power(optical));
        } else if (type == PortStencil.KILN) {
            boolean sealed = state.getValue(CharcoalKilnBlock.SEALED);
            if (mode == ProcessBuffer.RUNNING && sealed) {
                int count = 1 + Integer.bitCount(KilnCycle.sockets(program));
                int ticks = Math.max(0, KilnCycle.TICKS - KilnCycle.elapsed(program));
                head = Component.translatable(DIAL + "carbonizing", count, EngineeringUnits.duration(ticks / 20d));
            } else if (mode == ProcessBuffer.JAMMED && sealed) {
                head = Component.translatable(DIAL + "charcoal", 1 + Integer.bitCount(KilnCycle.sockets(program)));
            }
            if (details) {
                int left = state.getValue(CharcoalKilnBlock.HEAT);
                if (left > 0) meter = Component.translatable(DIAL + "retained", left);
                else if (state.getValue(CharcoalKilnBlock.RECOVERY)) meter = ForgingBench.line("kiln.reclaim");
            }
        } else if (type == PortStencil.BLAST) {
            var column = HotBlast.read(program);
            if (mode == ProcessBuffer.NO_STOCK) {
                if (fault == Role.FEED) head = ore(state.getValue(BlastFoundryBlock.ORE));
                else if (fault == Role.FUEL) head = Component.translatable(DIAL + "coal");
            } else if (mode == ProcessBuffer.IDLE && column.courses() > HotBlast.MAX) {
                head = Component.translatable(DIAL + "tall", HotBlast.MAX);
            }
            // A previous coal charge keeps its credit even if the column height changes.
            if (details && HotBlast.credit(program) > 0)
                meter = Component.translatable(DIAL + "casts", HotBlast.credit(program));
        } else if (type == PortStencil.THERMO && mode == ProcessBuffer.RUNNING) {
            head = Component.translatable(DIAL + "supplying");
        }
        if (details && !waterShown && state.getBlock() instanceof ProcessBuffer.Host host && host.tankCapacity() > 0)
            meter = glass(vessel, host, meter);
        return new Row(mode, head, meter);
    }

    private static Component ore(int filter) {
        if (filter != 1 && filter != 2) return Component.translatable(DIAL + "ore");
        return Component.translatable("factory.veilmatics.awaiting_sample",
                (filter == 1 ? Items.RAW_IRON : Items.RAW_COPPER).getDefaultInstance().getHoverName());
    }

    private static Component glass(ProcessBuffer vessel, ProcessBuffer.Host host, @Nullable Component meter) {
        int capacity = host.tankCapacity();
        var water = MeterReadouts.volume(vessel.waterMb(), capacity);
        // External sources can keep a condenser running with both internal chambers empty.
        if (host.hasCore()) return Component.translatable(DIAL + "inside", water,
                MeterReadouts.volume(vessel.lavaMb(), ProcessWater.QUENCH_LAVA_MB));
        if (meter != null) return Component.translatable(DIAL + "with_water", meter, water);
        return Component.translatable("status.veilmatics.buffer.water", water, EngineeringUnits.volume(capacity));
    }

    private static Row drum(int mode, int packed, boolean filling, boolean details) {
        var bank = PressureBank.read(packed);
        // The accent bit is a direction only during the last live stroke.
        String signal = mode == ProcessBuffer.RUNNING ? (filling ? "intake" : "exhaust")
                : (bank.strokes() > 0 ? "stored" : "empty");
        Component left = details ? Component.translatable(DIAL + "steam", EngineeringUnits.energy(bank.energyJ())) : null;
        return new Row(mode, Component.translatable(DIAL + signal), left);
    }
}
