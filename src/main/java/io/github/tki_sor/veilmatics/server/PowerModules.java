package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.ModuleRule.bit;
import static io.github.tki_sor.veilmatics.server.ModuleRule.keep;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.press.MotorTravel;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// A copied wire may reconnect at a real boundary joint, but not at an
/// arbitrary side just because a second factory is nearby. Keep the three
/// kinds of contact separate: a clipped load isn't a licence to tie two buses.
final class PowerModules implements ModuleRule {
    private static final Direction[] FACES = Direction.values();
    private static final int WIRE = 0, FEED = 1, LOAD = 2;

    @Override public boolean matches(BlockState live) {
        var block = live.getBlock();
        return PowerCableBlock.isConductor(live) || live.is(ContentRegistry.SHAFT.get())
                || live.is(ContentRegistry.WATER_WHEEL.get()) || block instanceof ShaftClutchBlock
                || block instanceof ShaftElbowBlock || block instanceof ShaftForkBlock
                || block instanceof ElectricMotorBlock || block instanceof PowerAccumulatorBlock
                || block instanceof CapacitorBankBlock || block instanceof SurplusCoilBlock || block instanceof CapacitorTapBlock
                || block instanceof DemandWatchBlock || block instanceof FlywheelStarterBlock
                || block instanceof MoonCellGeneratorBlock;
    }

    /// Never infer emptiness from the copyable shell: work, stored charge,
    /// and both recent crossing ledgers are deliberately absent from it.
    @Override public boolean removable(Source source) {
        var state = source.live();
        var block = state.getBlock();
        var level = source.level();
        var pos = source.pos();
        if (PowerCableBlock.loaded(level, pos) != state) return false;
        if (state.is(ContentRegistry.SHAFT.get()) || block instanceof ShaftElbowBlock
                || block instanceof ShaftForkBlock || block instanceof ShaftClutchBlock) return true;
        if (!PowerCircuit.settled(level, pos)) return false;
        if (block instanceof ElectricMotorBlock) return state.getValue(ElectricMotorBlock.WORK) == 0;
        if (block instanceof PowerCableBlock || block instanceof PowerDisconnectBlock) return true;
        if (block instanceof WireBridgeBlock)
            return state.getValue(WireBridgeBlock.OVER) == 0 && state.getValue(WireBridgeBlock.UNDER) == 0;
        if (block instanceof FeederGovernorBlock) return state.getValue(FeederGovernorBlock.LOAD) == 0;
        if (block instanceof SurplusCoilBlock) return true;
        if (block instanceof CapacitorTapBlock)
            return !state.getValue(CapacitorTapBlock.LIT)
                    && TransportBlockEntity.present(level, pos) instanceof CapacitorTapBlock.Lug lug
                    && lug.joules() == 0 && lug.ready(level.getGameTime());
        if (block instanceof CapacitorBankBlock) return state.getValue(CapacitorBankBlock.CHARGE) == 0;
        if (block instanceof PowerAccumulatorBlock) {
            return state.getValue(PowerAccumulatorBlock.CHARGE) == 0
                    && TransportBlockEntity.present(level, pos) instanceof PowerAccumulatorBlock.OutputClock clock
                    && clock.joules() == 0 && clock.ready(level.getGameTime());
        }
        if (block instanceof FlywheelStarterBlock)
            return state.getValue(FlywheelStarterBlock.STAGE) == 0
                    && TransportBlockEntity.present(level, pos) instanceof FlywheelStarterBlock.Spindle spindle
                    && spindle.joules() == 0;
        // No implicit opt-in for a new device, mounted accessory, history
        // gauge, heated cutout or a machine that might be holding a cell.
        return false;
    }

    @Override public List<Cost> extras(BlockState shell, Note note) {
        return RailSleeper.cost(shell);
    }

    @Override public BlockState shell(BlockState live) {
        var block = live.getBlock();
        if (block instanceof PowerCableBlock) return keep(live, RailSleeper.PLATED);
        if (block instanceof PowerDisconnectBlock) return PowerDisconnectBlock.layout(live);
        if (block instanceof FeederGovernorBlock) return keep(live, AXIS, FeederGovernorBlock.LIMIT);
        if (block instanceof ThermalBreakerBlock)
            return keep(live, AXIS, ThermalBreakerBlock.RETRY, ThermalBreakerBlock.SETTING);
        if (block instanceof SupplyYokeBlock)
            return keep(live, HORIZONTAL_FACING, SupplyYokeBlock.SECOND);
        if (block instanceof ShaftForkBlock) return keep(live, HORIZONTAL_FACING, ShaftForkBlock.PAWL);
        if (block instanceof CapacitorBankBlock) return block.defaultBlockState();
        if (block instanceof SurplusCoilBlock) return keep(live, SurplusCoilBlock.FACING);
        if (block instanceof CapacitorTapBlock) return keep(live, CapacitorTapBlock.FACING);
        if (block instanceof PowerAccumulatorBlock) return PowerAccumulatorBlock.layout(live);
        if (block instanceof DemandWatchBlock) return keep(live, DemandWatchBlock.OUTPUT);
        return keep(live, AXIS, HORIZONTAL_FACING);
    }

    @Override public BlockState rotate(BlockState shell, Rotation rotation) {
        // The positive and negative ends of a diode swap on some axis turns.
        if (shell.getBlock() instanceof PowerDisconnectBlock) return shell.rotate(rotation);
        return ModuleRule.turn(shell, rotation);
    }

    @Override public Note read(Source s) {
        if (s.live().getBlock() instanceof DemandWatchBlock
                && TransportBlockEntity.present(s.level(), s.pos()) instanceof DemandDial dial)
            return dial.contact() == 0 ? Note.of(dial.watch().notch())
                    : Note.of(dial.watch().notch(), dial.contact());
        if (!PowerCableBlock.isConductor(s.live())) return Note.EMPTY;
        int[] allowed = new int[3];
        for (var side : FACES) {
            if (!port(s.live(), side)) continue;
            var other = s.pos().relative(side);
            if (s.inside(other)) continue;
            var old = PowerCableBlock.loaded(s.level(), other);
            if (old == null || !PowerCableBlock.connects(s.level(), other, side, old)) continue;
            allowed[kind(old)] |= bit(side);
        }
        return (allowed[0] | allowed[1] | allowed[2]) == 0 ? Note.EMPTY : Note.of(allowed);
    }

    private static int kind(BlockState other) {
        if (PowerCableBlock.isConductor(other)) return WIRE;
        return PowerCableBlock.isSource(other) ? FEED : LOAD;
    }

    private static boolean port(BlockState state, Direction face) {
        if (state.getBlock() instanceof SupplyYokeBlock) return SupplyYokeBlock.port(state, face);
        if (state.getBlock() instanceof WireBridgeBlock) return WireBridgeBlock.allows(state, face);
        return state.getBlock() instanceof PowerCableBlock || state.getValue(AXIS) == face.getAxis();
    }

    @Override public int sockets(BlockState shell, Note note) {
        if (PowerCableBlock.isConductor(shell))
            return note.number(WIRE) | note.number(FEED) | note.number(LOAD);
        if (shell.getBlock() instanceof ElectricMotorBlock || shell.getBlock() instanceof ShaftForkBlock)
            return bit(shell.getValue(HORIZONTAL_FACING).getOpposite());
        if (shell.getBlock() instanceof ShaftElbowBlock) {
            var first = shell.getValue(HORIZONTAL_FACING);
            return bit(first) | bit(first.getClockWise());
        }
        if (shell.hasProperty(AXIS)) {
            var axis = shell.getValue(AXIS);
            return bit(axis.getPositive()) | bit(axis.getNegative());
        }
        return 0;
    }

    @Override public int conflict(Site site) {
        if (!PowerCableBlock.isConductor(site.state())) return terminalConflict(site);
        int wrong = 0;
        for (var side : FACES) {
            if (!port(site.state(), side)) continue;
            var other = site.pos().relative(side);
            if (site.inside(other)) continue;
            var live = PowerCableBlock.loaded(site.level(), other);
            if (live == null) { wrong |= bit(side); continue; }
            if (!PowerCableBlock.connects(site.level(), other, side, live)) continue;
            int exits = ModuleRule.turn(site.note().number(kind(live)), site.rotation());
            if ((exits & bit(side)) == 0) wrong |= bit(side);
        }
        return wrong;
    }

    /// Every terminal gets this check, even if a different installer owns
    /// its material or recipe. A legacy all-side inlet is not a request for
    /// a connection to all nearby networks when the drawing names a socket.
    static int terminalConflict(Site site) {
        var state = site.state();
        if (PowerCableBlock.isConductor(state)
                || !PowerCableBlock.isSource(state) && !PowerCableBlock.isConsumer(state)) return 0;
        int wrong = 0;
        for (var side : FACES) {
            var other = site.pos().relative(side);
            if (site.inside(other)) continue;
            var neighbor = PowerCableBlock.loaded(site.level(), other);
            if (neighbor == null || !PowerCableBlock.isConductor(neighbor) || !port(neighbor, side.getOpposite()))
                continue;
            if (connects(state, site.ports(), side) && !declared(state, site.ports(), side))
                wrong |= bit(side);
        }
        return wrong;
    }

    private static boolean declared(BlockState state, @Nullable MachinePorts ports, Direction face) {
        if (ports == null || ports.type() == null) return PowerCableBlock.connects(face.getOpposite(), state);
        var roles = ports.type().roles();
        return roles.contains(Role.POWER) && ports.side(Role.POWER) == face
                || roles.contains(Role.POWER_OUT) && ports.side(Role.POWER_OUT) == face;
    }

    /// Preview the physical connection from the terminal, not the wire.
    /// Unbound legacy terminals use their own (sometimes wider) defaults.
    private static boolean connects(BlockState state, @Nullable MachinePorts ports, Direction face) {
        if (ports == null || (ports.overrides() & POWER_BITS) == 0)
            return PowerCableBlock.connects(face.getOpposite(), state);
        return declared(state, ports, face);
    }

    private static final long POWER_BITS = 7L << (3 * Role.POWER.ordinal()) | 7L << (3 * Role.POWER_OUT.ordinal());

    /// Before the first site quote, draw only sleeves between parts of this
    /// drawing. The external network has not been checked; its pads stay hollow.
    static BlockState diagram(ModuleDrawing.Part wire, Map<BlockPos, ModuleDrawing.Part> parts) {
        var state = wire.shape();
        for (var face : FACES) {
            var next = parts.get(wire.offset().relative(face));
            if (next != null && connects(next.shape(), next.ports(), face.getOpposite()))
                state = PowerCableBlock.sleeve(state, face, true);
        }
        return state;
    }

    @Override public BlockState place(Site site) {
        var state = site.state();
        if (state.getBlock() instanceof CapacitorBankBlock) {
            for (var side : FACES) {
                var other = site.pos().relative(side);
                var planned = site.planned(other);
                var neighbor = planned == null ? PowerCableBlock.loaded(site.level(), other) : planned;
                state = state.setValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(side),
                        CapacitorBankBlock.joins(neighbor));
            }
            return state;
        }
        if (!(state.getBlock() instanceof PowerCableBlock)) return state;
        for (var side : FACES) {
            var other = site.pos().relative(side);
            var planned = site.planned(other);
            boolean on;
            if (planned != null) {
                on = connects(planned, site.plannedPorts(other), side.getOpposite());
            } else {
                var live = PowerCableBlock.loaded(site.level(), other);
                on = live != null && PowerCableBlock.connects(site.level(), other, side, live)
                        && (ModuleRule.turn(site.note().number(kind(live)), site.rotation()) & bit(side)) != 0;
            }
            state = PowerCableBlock.sleeve(state, side, on);
        }
        return state;
    }

    @Override public boolean install(Site site) {
        if (site.state().getBlock() instanceof DemandWatchBlock && site.note().number(0) != 0) {
            int notch = site.note().number(0);
            if (notch < 1 || notch > 4 || !(site.level().getBlockEntity(site.pos()) instanceof DemandDial dial))
                return false;
            dial.orient(site.note().number(1));
            dial.setNotch(site.level(), notch);
        }
        return true;
    }

    @Override public void ready(Site site) {
        var state = site.level().getBlockState(site.pos());
        if (state.getBlock() instanceof PowerDisconnectBlock) PowerDisconnectBlock.refresh(site.level(), site.pos(), state);
        if (PowerCableBlock.isConductor(state) || PowerCableBlock.isSource(state) || PowerCableBlock.isConsumer(state))
            PowerCableBlock.refreshMachinePorts(site.level(), site.pos(), state);
    }

    /// A bare press is a mechanical load. Only a copied motor train incurs
    /// grid demand. A disconnected motor contributes no second nameplate.
    static int pressWatts(Source source) {
        var first = source.live().getValue(MechanicalPressBlock.FACING).getClockWise();
        if (driver(source, first) != Driver.MOTOR && driver(source, first.getOpposite()) != Driver.MOTOR) return 0;
        var fast = source.live().getValue(MechanicalPressBlock.UPGRADED);
        int detents = ElectricMotorBlock.strokeCost(fast) * PressRule.READY;
        return (int) Math.round(Electrical.watts(
                Electrical.MOTOR_J * (double) detents / MotorTravel.STEPS, ModuleDemand.pressTicks(fast)));
    }

    /// Count the pump's electrical standby when its cable (or a direct source)
    /// is on the drawing too. A water-only shaft is a layout, not a promise
    /// that a stream or even a powered clutch will be present at the new site.
    static boolean wheelOnly(Source src) {
        var ports = src.ports();
        if (ports == null || driver(src, ports.side(Role.SHAFT)) != Driver.WHEEL) return false;
        Direction side = ports.side(Role.POWER);
        var other = src.pos().relative(side);
        if (!src.inside(other)) return true;
        var state = PowerCableBlock.loaded(src.level(), other);
        if (state == null) return false;
        if (PowerCableBlock.isConductor(state)) return !port(state, side.getOpposite());
        return !PowerCableBlock.isSource(state) || !PowerCableBlock.supplyPort(src.level(), other, state, side);
    }

    private enum Driver { NONE, MOTOR, WHEEL }

    /// Use only fittings in the selected region. Current wheel motion, grid
    /// charge and redstone are operating conditions and are not copied.
    private static Driver driver(Source src, Direction side) {
        var cursor = src.pos();
        int bend = 0;
        boolean fork = false;
        for (int d = 1; d <= PressRule.MAX_SHAFTS + 1; d++) {
            cursor = cursor.relative(side);
            if (!src.inside(cursor)) return Driver.NONE;
            var next = PowerCableBlock.loaded(src.level(), cursor);
            if (next == null) return Driver.NONE;
            if (next.getBlock() instanceof ElectricMotorBlock)
                return (fork || d > bend + 1) && next.getValue(ElectricMotorBlock.FACING) == side.getOpposite()
                        ? Driver.MOTOR : Driver.NONE;
            if (next.is(ContentRegistry.WATER_WHEEL.get()))
                return !fork && d > bend + 1 && next.getValue(AXIS) == side.getAxis()
                        ? Driver.WHEEL : Driver.NONE;
            if (next.getBlock() instanceof ShaftForkBlock) {
                if (bend != 0 || !ShaftForkBlock.outlet(next, side.getOpposite())) return Driver.NONE;
                bend = d;
                fork = true;
                side = next.getValue(ShaftForkBlock.FACING).getOpposite();
            } else if (next.getBlock() instanceof ShaftElbowBlock) {
                var out = ShaftElbowBlock.turn(next, side, d, bend);
                if (out == null) return Driver.NONE;
                bend = d;
                side = out;
            } else if (!(next.is(ContentRegistry.SHAFT.get()) || next.getBlock() instanceof ShaftClutchBlock)
                    || next.getValue(AXIS) != side.getAxis()) return Driver.NONE;
        }
        return Driver.NONE;
    }
}
