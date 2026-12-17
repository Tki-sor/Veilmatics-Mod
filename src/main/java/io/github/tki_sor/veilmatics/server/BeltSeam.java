package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.BeltLayout.Fault;
import io.github.tki_sor.veilmatics.server.BeltLayout.Step;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// Dock answers concern only a face, never the recipe, filter or contents behind it.
public final class BeltSeam {
    public static final int PENDING = -2, UNKNOWN = -1, CLOSED = 0, IN = 1, OUT = 2;
    static final int ORIGINAL = 8;
    private static final int OPEN = 4;
    private BeltSeam() {}

    public interface Sockets {
        int at(BlockPos machine, BlockState state, Direction face);
    }

    public record End(Fault fault, int stamp) {
        private static final End FREE = new End(Fault.NONE, OPEN);
        private static final End PENDING = new End(Fault.NONE, UNKNOWN);
    }

    public static boolean supported(BlockState state) {
        return supported(PortStencil.of(state));
    }

    private static boolean supported(PortStencil type) {
        return type != null && switch (type) {
            case PRESS, ELECTROLYSIS, ASSEMBLER, INFUSER, FURNACE, STEAM, SWAGE, WIRE, RIFFLE, CRUSHER, SALVAGE, HOIST, PAN, COPPICE, BLAST, JIG, LOCATOR,
                    RETORT, PLATING, PICKER, TWIN -> true;
            default -> false;
        };
    }

    public static int socket(MachinePorts ports, Direction face) {
        var type = ports.type();
        int role = type == PortStencil.JIG ? IN : 0;
        for (var key : type.roles()) {
            if (ports.side(key) != face) continue;
            role |= switch (key) {
                // The paired inlet bolts to the die, never to an incoming belt.
                case FEED -> type == PortStencil.TWIN ? 0 : IN;
                case REAGENT, CELL, FUEL -> IN;
                case MEDIUM -> type == PortStencil.ASSEMBLER || type == PortStencil.LOCATOR ? IN : 0;
                case COOLING -> type == PortStencil.FURNACE ? IN : 0;
                // Locator output is an unfinished set inside the paired die, never belt cargo.
                case PRODUCT, BYPRODUCT -> type == PortStencil.LOCATOR ? 0 : OUT;
                default -> 0;
            };
        }
        return role;
    }

    /// A locator slides an unfinished set directly into the die. A gripper
    /// reaches into its own layer only; a press and process trays can instead
    /// meet a raised belt lip. Stock, drive and filter state are not sockets.
    private static boolean beyondReach(PortStencil type, Slope slope, boolean fromMachine) {
        return fromMachine ? slope == Slope.DOWN &&
                (type == PortStencil.PICKER || type == PortStencil.JIG || type == PortStencil.TWIN)
                : type == PortStencil.PICKER && slope == Slope.UP;
    }

    static boolean sends(BlockState track, Direction side) {
        var forward = TransportBlock.output(track);
        return forward == side || track.getBlock() instanceof TransportBlock.Splitter
                && side.getAxis().isHorizontal() && forward != side.getOpposite();
    }

    /// M surveys both directions of a contact, including lateral loads.
    /// Face points from the machine toward the track. A splitter can push
    /// to a process hatch, but has no exposed billet for a press or picker.
    static boolean meets(MachinePorts ports, Direction face, BlockState track) {
        var type = ports.type();
        if (!supported(type)) return false;
        var kind = track.getBlock();
        var slope = ConveyorGeometry.slope(track);
        boolean deck = kind instanceof TransportBlock.Belt;
        int port = socket(ports, face);
        if ((port & IN) != 0 && sends(track, face.getOpposite())
                && !beyondReach(type, slope, false)) {
            if (type == PortStencil.PICKER || type == PortStencil.PRESS) return deck;
            if (type != PortStencil.JIG && type != PortStencil.LOCATOR || !(kind instanceof TransportBlock.Lift))
                return true;
        }
        if ((port & OUT) == 0 || beyondReach(type, slope, true)
                || kind instanceof LandingHeadBlock || kind instanceof PairingDrumBlock) return false;
        if (!deck && (type == PortStencil.PRESS || type == PortStencil.PICKER
                || type == PortStencil.JIG || type == PortStencil.TWIN)) return false;
        var flow = TransportBlock.output(track);
        return flow == face || deck && slope == Slope.FLAT && face.getAxis().isHorizontal()
                && flow.getAxis() != face.getAxis();
    }

    static boolean sample(BlockState state) {
        return state.getBlock() instanceof IndustrialAnalyzerBlock || state.getBlock() instanceof SampleCarouselBlock;
    }

    /// Single-height inlets and returns must not pick up a passing
    /// line or a slope whose low lip happens to face this block.
    static boolean levelTrack(BlockState state, Direction flow) {
        return state.getBlock() instanceof TransportBlock.Belt && ConveyorGeometry.slope(state) == Slope.FLAT
                && TransportBlock.output(state) == flow;
    }

    /// These heads both push a single piece into a flat corner or the
    /// foot of a ramp. Neither accepts stock from a belt at its rear.
    static boolean nozzle(BlockState state) {
        return state.getBlock() instanceof DemandFeederBlock || state.getBlock() instanceof FreightGateBlock
                || state.getBlock() instanceof CastingDiverterBlock;
    }

    static boolean pointsAt(BlockState state, Direction face) {
        if (state.getBlock() instanceof CastingDiverterBlock) return CastingDiverterBlock.branch(state) == face;
        return nozzle(state) && state.getValue(BlockStateProperties.HORIZONTAL_FACING) == face;
    }

    /// The belt direction selects the exchange at this rack, not a
    /// permanently assigned face. Incoming cargo needs a level landing.
    static boolean dispenses(BlockState dock, Direction side, BlockState track) {
        return dock.getBlock() instanceof CellDockBlock && side.getAxis().isHorizontal()
                && track.getBlock() instanceof TransportBlock.Belt && ConveyorGeometry.admits(track, side, false, false);
    }

    private static int freight(BlockState state, Direction face) {
        if (face.getAxis().isHorizontal() && (state.getBlock() instanceof SampleCarouselBlock
                || state.getBlock() instanceof CellDockBlock)) return IN | OUT;
        if (sample(state) || state.getBlock() instanceof FreightHubBlock) return IN;
        if (nozzle(state)) return pointsAt(state, face) ? OUT : CLOSED;
        return UNKNOWN;
    }

    private static int track(BlockState live) {
        return 32 + TransportBlock.output(live).ordinal() * 3 + ConveyorGeometry.slope(live).ordinal();
    }

    /// One arrow pointing into the new cell extends it. A receiving socket can
    /// likewise pull the arrow towards it. Two different suggestions cancel out.
    public static Direction suggest(Level level, BlockPos pos, Direction remembered,
                                    Direction current, Sockets sockets) {
        int mask = 0;
        for (var toward : Direction.Plane.HORIZONTAL) {
            var next = pos.relative(toward);
            if (!BeltLayout.present(level, next)) continue;
            var state = level.getBlockState(next);
            if (state.getBlock() instanceof TransportBlock.Horizontal) {
                var exit = TransportBlock.output(state);
                if (SpurArmBlock.opens(level, next, state, toward.getOpposite()))
                    mask |= 1 << toward.getOpposite().get2DDataValue();
                if (exit == toward.getOpposite() && ConveyorGeometry.slope(state) != Slope.UP)
                    mask |= 1 << exit.get2DDataValue();
                if (exit == toward && ConveyorGeometry.slope(state) != Slope.DOWN
                        && ConveyorGeometry.admits(state, toward, false, false))
                    mask |= 1 << exit.get2DDataValue();
            } else if (state.isAir()) {
                var low = level.getBlockState(next.below());
                if (low.getBlock() instanceof TransportBlock.Belt) {
                    var exit = TransportBlock.output(low);
                    var grade = ConveyorGeometry.slope(low);
                    if (grade == Slope.UP && exit == toward.getOpposite() || grade == Slope.DOWN && exit == toward)
                        mask |= 1 << exit.get2DDataValue();
                }
            } else {
                var face = toward.getOpposite();
                int port = freight(state, face);
                if (state.getBlock() instanceof RopeLoaderBlock) port = LiftModules.mouth(level, next, state, face);
                else if (supported(state)) port = sockets.at(next, state, face);
                if (port == IN) mask |= 1 << toward.get2DDataValue();
                if (port == OUT) mask |= 1 << toward.getOpposite().get2DDataValue();
                if (port == (IN | OUT)) return current;
            }
        }
        if (mask == 0) return remembered;
        return Integer.bitCount(mask) == 1 ? Direction.from2DDataValue(Integer.numberOfTrailingZeros(mask)) : current;
    }

    /// A pre-existing rear belt facing across this lane may simply pass by.
    /// Do not confuse an adjacent parallel line with a required connection.
    public static End inspect(Level level, Step step, boolean inlet, Sockets sockets) {
        return inspect(level, step, inlet, sockets, step.built());
    }

    /// Ignore the back of a belt that already existed before the player started.
    /// A newly paid endpoint is still part of this order even after its first ACK.
    public static End inspect(Level level, Step step, boolean inlet, Sockets sockets, boolean original) {
        if (original && step.built()) return new End(Fault.NONE, ORIGINAL);
        var pos = inlet ? step.inlet() : step.outlet();
        if (!BeltLayout.present(level, pos)) return End.PENDING;
        var state = level.getBlockState(pos);
        var flow = step.exit();
        if (state.isAir()) {
            var below = level.getBlockState(pos.below());
            if (!(below.getBlock() instanceof TransportBlock.Belt)) return End.FREE;
            if (inlet) {
                if (ConveyorGeometry.slope(below) != Slope.UP || TransportBlock.output(below) != flow) return End.FREE;
                return new End(Fault.NONE, track(below));
            }
            if (ConveyorGeometry.slope(below) == Slope.UP && TransportBlock.output(below) == flow.getOpposite())
                return new End(Fault.REVERSED, track(below));
            if (ConveyorGeometry.slope(below) != Slope.DOWN) return End.FREE;
            return new End(ConveyorGeometry.admits(below, flow, true, false) ? Fault.NONE : Fault.RAMP, track(below));
        }
        if (state.getBlock() instanceof TransportBlock) {
            if (inlet) {
                if (SpurArmBlock.opens(level, pos, state, flow))
                    return new End(step.grade() == Slope.FLAT ? Fault.NONE : Fault.RAMP, track(state) + 32);
                if (TransportBlock.output(state) != flow) return End.FREE;
                return new End(ConveyorGeometry.slope(state) == Slope.UP ? Fault.RAMP : Fault.NONE, track(state));
            }
            return new End(ConveyorGeometry.admits(state, flow, false, false) ? Fault.NONE
                    : TransportBlock.output(state) == flow.getOpposite() ? Fault.REVERSED : Fault.CLOSED, track(state));
        }
        var face = inlet ? flow : flow.getOpposite();
        int port = freight(state, face);
        // Both trays take samples from raised approaches. Only a level
        // return can catch an outbound sample sliding off the carousel.
        if (sample(state)) {
            if (!inlet) return new End(Fault.NONE, IN);
            if (state.getBlock() instanceof SampleCarouselBlock)
                return new End(step.grade() == Slope.FLAT ? Fault.NONE : Fault.RAMP, OUT);
            return new End(Fault.INPUT, IN);
        }
        boolean roller = port != UNKNOWN;
        if (!roller) {
            if (!supported(state)) return End.FREE;
            port = sockets.at(pos, state, face);
            if (port == UNKNOWN) return End.PENDING;
        }
        if ((port & (inlet ? OUT : IN)) != 0) {
            boolean tooHigh = roller ? (inlet ? step.grade() == Slope.DOWN : step.grade() != Slope.FLAT)
                    : beyondReach(PortStencil.of(state), step.grade(), inlet);
            return new End(tooHigh ? Fault.RAMP : Fault.NONE, port);
        }
        return new End(port == CLOSED ? Fault.CLOSED : inlet ? Fault.INPUT : Fault.OUTPUT, port);
    }
}
