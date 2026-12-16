package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.EqualizingValveBlock.Mode;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.GravityRule;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.WindStroke;
import net.minecraft.network.chat.Component;

/// No registry, world or Jade installation needed to verify the public readings.
final class MeterReadoutTest {
    private static final String DIAL = "factory.veilmatics.dial.";
    private static final String WINCH = "status.veilmatics.gravity_winch.";
    private MeterReadoutTest() {}

    private static void check(boolean value) {
        if (!value) throw new AssertionError("incorrect workshop meter");
    }

    static void run() {
        for (Mode mode : Mode.values()) {
            var result = HydraulicReadouts.balance(mode, true);
            check(result.head().equals(mode.label()));
            check(HydraulicReadouts.balance(mode, false).readout() == null);
            switch (mode) {
                case NORTH, SOUTH, EAST, WEST -> check(result.mode() == ProcessBuffer.RUNNING && result.readout() != null);
                case UNPAIRED, DUPLICATE -> check(result.mode() == ProcessBuffer.JAMMED && result.readout() == null);
                case LEVEL -> check(result.mode() == ProcessBuffer.IDLE && result.readout() == null);
                default -> check(result.mode() == ProcessBuffer.PAUSED && result.readout() == null);
            }
        }
        check(Component.translatable("factory.veilmatics.side.west").append(" → ")
                .append(Component.translatable("factory.veilmatics.side.east"))
                .equals(HydraulicReadouts.balance(Mode.EAST, true).readout()));
        var rotor = new WindStroke();
        rotor.drive(54, false, false);
        check(MeterReadouts.rotor(rotor.loaded(54)).mode() == ProcessBuffer.RUNNING);
        // The foils are still coasting, but the paid interval has expired.
        check(MeterReadouts.rotor(rotor.loaded(54 + PowerWindow.TICKS)).mode() == ProcessBuffer.IDLE);
        check(MeterReadouts.lunar(true, 0, true).mode() == ProcessBuffer.RUNNING);
        check(MeterReadouts.lunar(false, 0, true).mode() == ProcessBuffer.IDLE);
        check(MeterReadouts.lunar(false, 3750, false).readout() == null);
        var coil = MeterReadouts.lunar(false, 3750, true);
        check(coil.detail() == FactoryInspection.Detail.ENERGY);
        check(Component.translatable("machine_ports.veilmatics.gauge.charge", "3.75 kJ").equals(coil.readout()));
        for (int target : new int[]{2, 4, 8}) {
            for (int bars = 0; bars <= 8; bars++) {
                var shortLine = MeterReadouts.battery(bars, target, false);
                var longLine = MeterReadouts.battery(bars, target, true);
                check(shortLine.head().equals(longLine.head()) && shortLine.readout() == null);
                check(Component.translatable(DIAL + "target",
                        EngineeringUnits.energy(target * Electrical.STORAGE_STEP_J), "4 kJ").equals(longLine.readout()));
                if (bars == 0) check(shortLine.head().equals(Component.translatable(DIAL + "under")));
                if (bars == 8) check(shortLine.head().equals(Component.translatable("status.veilmatics.power_accumulator.full")));
            }
        }
        // Removing even the last guide with weight suspended must never
        // advertise "no frame" or "at top" instead of the engaged brake.
        for (int n = 0; n <= GravityRule.LEVELS; n++) {
            for (int latch = 0; latch <= n; latch++) {
                var tower = new GravityRule.Stack(n, latch);
                int full = tower.capacity() * 5;
                var top = MeterReadouts.weight(tower.display(full), false);
                check(top.readout() == null);
                check(top.head().equals(Component.translatable(WINCH + (n == 0 ? "empty" : "full"))));
                if (n < GravityRule.LEVELS) {
                    var brake = MeterReadouts.weight(tower.display(full + 1), true);
                    check(brake.head().equals(Component.translatable(WINCH + "brake")));
                    check(brake.readout() == null);
                }
                if (n > 0) {
                    var near = MeterReadouts.weight(tower.display(full - 1), true);
                    check(!near.head().equals(top.head()));
                    if (latch > 0)
                        check(Component.translatable(DIAL + "stop", latch).equals(near.readout()));
                }
            }
        }
        check(MeterReadouts.discharge(ProcessBuffer.RUNNING, 0, true) == null);
        check(MeterReadouts.discharge(ProcessBuffer.JAMMED, 1000, true) == null);
        check(MeterReadouts.discharge(ProcessBuffer.RUNNING, 125, false) == null);
        check(Component.translatable(DIAL + "delivery", "125 mB")
                .equals(MeterReadouts.discharge(ProcessBuffer.RUNNING, 125, true)));
    }
}
