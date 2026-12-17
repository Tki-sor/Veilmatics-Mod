package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.CaseRollerEntity;
import io.github.tki_sor.veilmatics.server.Counterweight;
import io.github.tki_sor.veilmatics.server.FloatSwitch;
import io.github.tki_sor.veilmatics.server.FloatSwitchBlock;
import io.github.tki_sor.veilmatics.server.HeadRunnerBlock;
import io.github.tki_sor.veilmatics.server.HydraulicDrive;
import io.github.tki_sor.veilmatics.server.LavaLadleBlock;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.MoonArmature;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.CapacitorBankBlock;
import io.github.tki_sor.veilmatics.server.PowerAccumulatorBlock;
import io.github.tki_sor.veilmatics.server.AnalyzerEntity;
import io.github.tki_sor.veilmatics.server.PhaseLensBlock;
import io.github.tki_sor.veilmatics.server.SampleCarouselEntity;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.RelayPumpBlock;
import io.github.tki_sor.veilmatics.server.RidgeDrive;
import io.github.tki_sor.veilmatics.server.RiserGlassBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.server.TwinOutfeedEntity;
import io.github.tki_sor.veilmatics.server.WeirBlock;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.lang.ref.WeakReference;
import java.util.Locale;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// One local read of the existing public lamp. Never inspect a storage
/// capability or request private data for a block under the crosshair.
final class FactoryInspection {
    enum Detail { NOTE, FLUID, ENERGY, CARGO }

    record Row(int mode, Component head, @Nullable Component readout, Detail detail) {
        Row(int mode, Component head, @Nullable Component readout) {
            this(mode, head, readout, Detail.NOTE);
        }
    }

    private @Nullable BlockPos observed;
    private long time;
    private WeakReference<ClientLevel> world = new WeakReference<>(null);
    private PressWatch press = new PressWatch();
    private CapacitorBankBlock.@Nullable Reading storage;
    private @Nullable BlockState storageState;

    static boolean announces(PortStencil type) {
        return switch (type) {
            case STEAM, ELECTROLYSIS, CONDENSER, FURNACE, ASSEMBLER, INFUSER, LADLE, SOLAR,
                    THERMO, RIFFLE, CRUSHER, CRUSHER_ROLL, SALVAGE, MAGNET, LATHE, SAWMILL, HOIST, THROTTLE, SWAGE, WIRE, DRUM, CRANK, BLAST, RETORT, PLATING, GLASS, POLISHER, COPPICE, KILN, PAN, BUCKET_DOCK -> true;
            default -> false;
        };
    }

    static Component reason(PortStencil type, int mode, @Nullable Role fault, int program) {
        if (type == PortStencil.LADLE && program > 0 && mode != ProcessBuffer.IDLE)
            return LavaLadleBlock.Phase.read(program).message();
        if (mode == ProcessBuffer.NO_STOCK) {
            if (fault == Role.HEAT_IN)
                return Component.translatable("status.veilmatics.impulse_turbine.empty");
            if (fault == Role.MEDIUM && (type == PortStencil.THERMO || type == PortStencil.CONDENSER))
                return Component.translatable("factory.veilmatics.missing", Blocks.LAVA.getName());
            if (fault == Role.FEED || fault == Role.REAGENT) {
                var material = MachineRoleLabels.material(type, fault, program);
                if (material != null) return Component.translatable("factory.veilmatics.missing", material);
            }
        }
        return MachineRoleLabels.status(type, mode, fault);
    }

    /// These samples carry one half-second delivery. Once it ages out,
    /// a stationary wheel is no longer evidence of flow.
    static Row runner(HeadRunnerBlock.Stage stage, int delivered, boolean details) {
        boolean flow = stage == HeadRunnerBlock.Stage.FLOW || stage == HeadRunnerBlock.Stage.SPILL;
        if (flow && delivered == 0) stage = HeadRunnerBlock.Stage.IDLE;
        int mode = switch (stage) {
            case IDLE, FULL -> ProcessBuffer.IDLE;
            case HOLD -> ProcessBuffer.PAUSED;
            case FLOW, SPILL -> ProcessBuffer.RUNNING;
            default -> ProcessBuffer.DRY;
        };
        return new Row(mode, stage.label(), details && mode == ProcessBuffer.RUNNING
                ? Component.literal(EngineeringUnits.flow(2 * delivered)) : null);
    }

    static Row weir(WeirBlock.Stage stage, int main, int spill, boolean details) {
        boolean flow = switch (stage) {
            case PRIME, OVER, BOTH, TOP -> true;
            default -> false;
        };
        if (flow && main + spill == 0) stage = WeirBlock.Stage.IDLE;
        int mode = switch (stage) {
            case OFF -> ProcessBuffer.PAUSED;
            case IDLE, FULL -> ProcessBuffer.IDLE;
            case PRIME, OVER, BOTH, TOP -> ProcessBuffer.RUNNING;
            default -> ProcessBuffer.DRY;
        };
        Component rates = null;
        if (details && mode == ProcessBuffer.RUNNING)
            rates = Component.translatable("status.veilmatics.spill_weir.main", EngineeringUnits.flow(2 * main))
                    .append("  ·  ").append(Component.translatable("status.veilmatics.spill_weir.spill",
                            EngineeringUnits.flow(2 * spill)));
        return new Row(mode, stage.label(), rates);
    }

    /// The case dial sends a band (0–15), not its stored charge in joules.
    /// Report the actual phase and cargo rather than decoding a fictitious meter.
    static Row roller(CaseRollerEntity.Phase phase, CaseRollerEntity.Job job, int units) {
        if (phase == CaseRollerEntity.Phase.IDLE)
            return new Row(ProcessBuffer.IDLE, Component.translatable("factory.veilmatics.hold"), null);
        int mode = switch (phase) {
            case RUN, SENT -> ProcessBuffer.RUNNING;
            case RETURN, JAM -> ProcessBuffer.JAMMED;
            case POWER -> ProcessBuffer.UNPOWERED;
            case PAUSED -> ProcessBuffer.PAUSED;
            default -> ProcessBuffer.NO_STOCK;
        };
        String key = "status.veilmatics.roller.";
        var task = Component.translatable(key + "job." + job.name().toLowerCase(Locale.ROOT));
        var head = switch (phase) {
            case POWER -> MachineRoleLabels.status(PortStencil.ROLLER, mode, Role.POWER);
            case RUN -> task;
            default -> Component.translatable(key + phase.name().toLowerCase(Locale.ROOT), task, units);
        };
        return new Row(mode, head, null);
    }

    @Nullable Row read(ClientLevel level, BlockPos pos, BlockState state, boolean details, boolean waterShown) {
        if (!WorkshopPicking.loaded(level, pos)) return null;
        var type = PortStencil.of(state);
        long tick = level.getGameTime();
        if (type == PortStencil.PRESS) {
            if (!pos.equals(observed) || !world.refersTo(level) || tick < time || tick - time > 10) {
                press = new PressWatch();
                world = new WeakReference<>(level);
                observed = pos.immutable();
            }
            time = tick;
            var phase = press.observe(state.getValue(MechanicalPressBlock.PROGRESS), tick, PressWorks.stoppedAt(level, pos) != null);
            return new Row(phase.mode, phase.label, null);
        }
        if (type == PortStencil.ACCUMULATOR || state.getBlock() instanceof CapacitorBankBlock) {
            if (storage == null || state != storageState || !pos.equals(observed)
                    || !world.refersTo(level) || tick < time || tick - time >= 5) {
                storage = CapacitorBankBlock.readCards(level, pos);
                storageState = state;
                world = new WeakReference<>(level);
                observed = pos.immutable();
                time = tick;
            }
            int bars = state.getValue(PowerAccumulatorBlock.CHARGE);
            if (type != PortStencil.ACCUMULATOR) return MeterReadouts.capacitor(bars, storage, details);
            int target = PowerAccumulatorBlock.target(state);
            return storage.groups() == 0 ? MeterReadouts.battery(bars, target, details)
                    : MeterReadouts.bank(bars, target, storage, details);
        }
        observed = null;
        if (state.getBlock() instanceof PhaseLensBlock) {
            var optic = PhaseLensBlock.inspect(level, pos);
            return new Row(optic.mode(), optic.head(), optic.branches());
        }
        if (!state.hasBlockEntity()) return HydraulicReadouts.read(state, null, details);
        if (type == PortStencil.PICKER || type == PortStencil.JIG || type == PortStencil.LOCATOR) {
            var cell = WorkcellLabels.read(level, pos, FactoryPorts.wiring(pos));
            if (cell == null) return null;
            return new Row(cell.mode(), cell.status(details), details ? cell.work(true) : null);
        }
        var device = level.getBlockEntity(pos);
        if (device instanceof SampleCarouselEntity table) {
            int signal = switch (table.mode()) {
                case IDLE, QUEUED -> ProcessBuffer.IDLE;
                case TURNING, RETURNING -> ProcessBuffer.RUNNING;
                case UNLOADED, PAUSED -> ProcessBuffer.PAUSED;
                case SURPLUS, NO_BENCH, BLOCKED, RETURN_BLOCKED -> ProcessBuffer.JAMMED;
            };
            return new Row(signal, table.status(), null);
        }
        if (device instanceof AnalyzerEntity lab) return MeterReadouts.research(lab, tick, details);
        var gaugeRow = HydraulicReadouts.read(state, device, details);
        if (gaugeRow != null) return gaugeRow;
        if (device instanceof FloatSwitch gauge && state.getBlock() instanceof FloatSwitchBlock)
            return MeterReadouts.contact(state.getValue(FloatSwitchBlock.POWERED), gauge.visible(), gauge.setting(), details);
        if (details && device instanceof ProcessBuffer tank && state.getBlock() instanceof ProcessBuffer.Host host
                && (type == PortStencil.TANK || host instanceof RiserGlassBlock))
            return MeterReadouts.reservoir(tank.waterMb(), host.tankCapacity(), tank.floorBuckets(),
                    host instanceof RiserGlassBlock);
        if (device instanceof RidgeDrive hub) return MeterReadouts.rotor(hub.rotor().loaded(tick));
        if (device instanceof MoonArmature rotor)
            return MeterReadouts.lunar(rotor.live(tick), rotor.indicatedJ(), details);
        if (device instanceof Counterweight lift) return MeterReadouts.weight(lift.marker(), details);
        if (device instanceof HeadRunnerBlock.Spindle shaft) return runner(shaft.stage(), shaft.lastMb(tick), details);
        if (device instanceof WeirBlock.Flume gate) return weir(gate.stage(), gate.main(tick), gate.spill(tick), details);
        if (device instanceof CaseRollerEntity cases) return roller(cases.phase(), cases.job(), cases.units());
        if (device instanceof TwinOutfeedEntity arms) {
            int items = Integer.bitCount(arms.loadMask() & 3);
            boolean waiting = arms.stalled();
            int mode = items == 0 || waiting ? ProcessBuffer.IDLE : ProcessBuffer.RUNNING;
            String label = items == 0 ? "hold" : arms.braked() ? "pause" : waiting ? "awaiting_pickup" : "active";
            return new Row(mode, Component.translatable("factory.veilmatics." + label),
                    details && items > 0 && arms.icon() != Items.AIR
                            ? arms.icon().getDefaultInstance().getHoverName().copy().append(" × " + items) : null, Detail.CARGO);
        }
        if (device instanceof TransportBlockEntity belt) {
            var item = belt.cargo();
            if (item.isEmpty()) return null;
            boolean wait = belt.waitingForOutput(tick);
            return FreightReadouts.cargo(wait ? ProcessBuffer.IDLE : ProcessBuffer.RUNNING,
                    wait ? "awaiting_pickup" : "active", belt.slip(), details ? item.getHoverName() : null);
        }
        if (device instanceof HydraulicDrive pump && (type == PortStencil.PUMP || type == PortStencil.RELAY)) {
            int mode = pump.mode();
            var status = type == PortStencil.RELAY && mode != ProcessBuffer.IDLE
                    ? RelayPumpBlock.Phase.byCode(pump.relayPhase()).message()
                    : MachineRoleLabels.status(type, mode, null);
            return new Row(mode, status, MeterReadouts.discharge(mode, pump.deliveredMb(tick), details));
        }
        if (type == null) {
            var row = WorkcellLabels.auxiliary(device, details);
            return row != null ? row : LiftReadouts.read(device, details);
        }
        if (!announces(type) || !(device instanceof ProcessBuffer vessel)) return null;
        return HeatReadouts.read(type, state, vessel, details, waterShown);
    }
}
