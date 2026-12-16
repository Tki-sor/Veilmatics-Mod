package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.FactoryInspection.Detail;
import io.github.tki_sor.veilmatics.client.FactoryInspection.Row;
import io.github.tki_sor.veilmatics.server.PowerAccumulatorBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.GravityRule;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/// Read the same marks the player can see on the machine. A stopped rotor
/// does not say why it stopped; a mechanical scale is not a power meter.
final class MeterReadouts {
    private static final String CHARGE = "status.veilmatics.power_accumulator.";
    private static final String WINCH = "status.veilmatics.gravity_winch.";
    private static final String DIAL = "factory.veilmatics.dial.";

    private MeterReadouts() {}

    static Row rotor(boolean loaded) {
        // Wind can drive a shaft directly. Don't imply it is producing electricity.
        return new Row(loaded ? ProcessBuffer.RUNNING : ProcessBuffer.IDLE,
                Component.translatable(loaded ? DIAL + "turning" : "factory.veilmatics.hold"), null);
    }

    static Row lunar(boolean delivering, int storedJ, boolean details) {
        // The last paid stroke can drain the coil without a cell in the input.
        // Only this indicator, not the four-kilojoule block state, has the tail.
        String label = delivering ? DIAL + "supplying"
                : storedJ > 0 ? CHARGE + "ready" : "factory.veilmatics.hold";
        return new Row(delivering ? ProcessBuffer.RUNNING : ProcessBuffer.IDLE, Component.translatable(label),
                details ? Component.translatable("machine_ports.veilmatics.gauge.charge",
                        EngineeringUnits.energy(storedJ)) : null, Detail.ENERGY);
    }

    static Row battery(int bars, int target, boolean details) {
        // A dark first bar includes a partial charge. It cannot prove an
        // empty battery. Neither an attached load nor a power flow is public.
        int max = PowerAccumulatorBlock.CAPACITY;
        Component label = bars == max ? Component.translatable(CHARGE + "full")
                : bars == 0 ? Component.translatable(DIAL + "under")
                : Component.translatable(DIAL + "bars", bars, max);
        return new Row(ProcessBuffer.IDLE, label, details ? Component.translatable(DIAL + "target",
                EngineeringUnits.energy(target * Electrical.STORAGE_STEP_J),
                EngineeringUnits.energy(Electrical.STORAGE_STEP_J)) : null);
    }

    static Row weight(int marker, boolean details) {
        // Removing a guide clamps the visible height. Check the brake before
        // drawing any conclusion about the weight or its remaining capacity.
        int levels = GravityRule.height(marker);
        if (GravityRule.braked(marker))
            return new Row(ProcessBuffer.JAMMED, Component.translatable(WINCH + "brake"), null);
        if (levels == 0)
            return new Row(ProcessBuffer.NO_STOCK, Component.translatable(WINCH + "empty"), null);
        float raised = GravityRule.blocks(marker);
        int stop = GravityRule.latch(marker);
        var label = raised == levels ? Component.translatable(WINCH + "full")
                : Component.translatable(DIAL + "weight", EngineeringUnits.number(raised), levels);
        return new Row(ProcessBuffer.IDLE, label, !details ? null : stop > 0
                ? Component.translatable(DIAL + "stop", stop)
                : Component.translatable(WINCH + "rated", EngineeringUnits.energy(levels * GravityRule.LEVEL_J)));
    }

    static @Nullable Component discharge(int mode, int movedMb, boolean details) {
        // The same pump can release an entire bucket, or only what a machine
        // has room for. This is a delivery size, not a sustained rate.
        if (!details || mode != ProcessBuffer.RUNNING || movedMb <= 0) return null;
        return Component.translatable(DIAL + "delivery", EngineeringUnits.volume(movedMb));
    }
}
