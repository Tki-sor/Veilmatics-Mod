package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.FactoryInspection.Detail;
import io.github.tki_sor.veilmatics.client.FactoryInspection.Row;
import io.github.tki_sor.veilmatics.server.AnalyzerEntity;
import io.github.tki_sor.veilmatics.server.CapacitorBankBlock;
import io.github.tki_sor.veilmatics.server.PowerAccumulatorBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.FloatContact;
import io.github.tki_sor.veilmatics.simulation.GravityRule;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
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

    static Row capacitor(int bars, CapacitorBankBlock.Reading stack, boolean details) {
        String action = stack.partial() ? "open" : stack.connected() ? "linked" : "isolated";
        return new Row(ProcessBuffer.IDLE,
                Component.translatable(DIAL + "card", EngineeringUnits.energy(bars * Electrical.STORAGE_STEP_J)),
                details ? Component.translatable(DIAL + action, stack.groups(),
                        EngineeringUnits.energy(stack.joules())) : null);
    }

    static Row bank(int bars, int target, CapacitorBankBlock.Reading stack, boolean details) {
        int units = stack.groups() + 1;
        int available = stack.joules() + bars * Electrical.STORAGE_STEP_J;
        int capacity = Electrical.ACCUMULATOR_J * units;
        var head = Component.translatable(DIAL + "bank", EngineeringUnits.energy(available),
                EngineeringUnits.energy(capacity));
        if (!details) return new Row(ProcessBuffer.IDLE, head, null);
        var detail = stack.partial() ? Component.translatable(DIAL + "open", stack.groups(),
                EngineeringUnits.energy(stack.joules())) : Component.translatable(DIAL + "set",
                stack.groups(), EngineeringUnits.energy(target * units * Electrical.STORAGE_STEP_J));
        return new Row(ProcessBuffer.IDLE, head, detail);
    }

    static Row research(AnalyzerEntity lab, long tick, boolean details) {
        String key = "factory.veilmatics.lab.";
        var count = lab.visibleCount();
        var tray = details ? Component.translatable(key + "tray", count, lab.getContainerSize()) : null;
        int power = lab.inputAt(tick);
        return switch (lab.mode()) {
            case WORKING -> new Row(power > 0 ? ProcessBuffer.RUNNING : ProcessBuffer.IDLE,
                    Component.translatable(key + (lab.starvedAt(tick) ? "limited" : "analyzing"),
                            lab.sample().getHoverName(), lab.percentAt(tick)),
                    details && power > 0 ? Component.translatable(key + "input", EngineeringUnits.power(power), tray) : tray);
            case OFFLINE -> new Row(ProcessBuffer.UNPOWERED,
                    Component.translatable(key + "offline", lab.percentAt(tick)), tray);
            case UNLOADED -> new Row(ProcessBuffer.PAUSED,
                    Component.translatable("status.veilmatics.industrial_analyzer.unloaded"), tray);
            case PAUSED -> new Row(ProcessBuffer.PAUSED, Component.translatable(key
                    + (ResearchClient.view().paused() ? "paused" : "signal")), tray);
            case WAITING -> new Row(count == lab.getContainerSize() ? ProcessBuffer.JAMMED : ProcessBuffer.NO_STOCK,
                    lab.nextSample() == null ? Component.translatable(key + (count == lab.getContainerSize() ? "full" : "waiting"))
                            : Component.translatable("factory.veilmatics.missing", lab.nextSample().getDefaultInstance().getHoverName()), tray);
            case IDLE -> new Row(ProcessBuffer.IDLE, Component.translatable(key + (ResearchClient.view().project().isEmpty()
                    ? count == 0 ? "choose" : "spare" : "standby")), tray);
        };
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

    static Row contact(boolean powered, boolean visible, FloatContact stops, boolean details) {
        // The client sees the rod's two detents, not the capacity behind
        // the wall. An inverted switch closes on the falling edge.
        if (!visible) return new Row(ProcessBuffer.NO_STOCK, Component.translatable("float_switch.veilmatics.missing"), null);
        var output = Component.translatable("float_switch.veilmatics." + (powered ? "on" : "off"));
        Component setting = null;
        if (details) {
            boolean low = stops.inverted();
            setting = Component.translatable(DIAL + (low ? "float_low" : "float_high"),
                    (stops.hot() ? Blocks.LAVA : Blocks.WATER).getName(),
                    low ? stops.low() : stops.high(), low ? stops.high() : stops.low(), FloatContact.STOPS);
        }
        return new Row(powered ? ProcessBuffer.RUNNING : ProcessBuffer.IDLE, output, setting);
    }

    /// Reservoir bodies display their own sight glass, not the capacity
    /// of a tower that may extend outside the loaded area.
    static Row reservoir(int level, int capacity, int floor, boolean extension) {
        var mark = Component.translatable(DIAL + (extension ? "section_level" : "base_level"),
                volume(level, capacity), EngineeringUnits.volume(capacity));
        if (extension) return new Row(ProcessBuffer.IDLE, mark, null);
        var stop = floor == 0 ? Component.translatable(DIAL + "free") :
                Component.translatable(DIAL + "reserve", EngineeringUnits.volume(floor * ProcessWater.BUCKET_MB));
        return new Row(ProcessBuffer.IDLE, stop, mark, Detail.FLUID);
    }

    static String volume(int amount, int capacity) {
        // Between empty and full the actual level can move within one
        // quantized band before a sight-glass update reaches the client.
        return (amount > 0 && amount < capacity ? "≈" : "") + EngineeringUnits.volume(amount);
    }

    static @Nullable Component discharge(int mode, int movedMb, boolean details) {
        // The same pump can release an entire bucket, or only what a machine
        // has room for. This is a delivery size, not a sustained rate.
        if (!details || mode != ProcessBuffer.RUNNING || movedMb <= 0) return null;
        return Component.translatable(DIAL + "delivery", EngineeringUnits.volume(movedMb));
    }
}
