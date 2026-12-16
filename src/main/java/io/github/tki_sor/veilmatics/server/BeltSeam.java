package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.BeltLayout.Fault;
import io.github.tki_sor.veilmatics.server.BeltLayout.Step;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/// Dock answers concern only a face, never the recipe, filter or contents behind it.
public final class BeltSeam {
    public static final int UNKNOWN = -1, CLOSED = 0, IN = 1, OUT = 2;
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
        var type = PortStencil.of(state);
        return type != null && switch (type) {
            case PRESS, ELECTROLYSIS, ASSEMBLER, INFUSER, FURNACE, STEAM, SWAGE, RIFFLE, BLAST, JIG, LOCATOR,
                    PICKER, TWIN -> true;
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
                case PRODUCT, BYPRODUCT -> OUT;
                default -> 0;
            };
        }
        return role;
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
            } else if (supported(state)) {
                int port = sockets.at(next, state, toward.getOpposite());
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
        if (!supported(state)) return End.FREE;
        int port = sockets.at(pos, state, inlet ? flow : flow.getOpposite());
        if (port == UNKNOWN) return End.PENDING;
        if ((port & (inlet ? OUT : IN)) != 0) return new End(Fault.NONE, port);
        return new End(port == CLOSED ? Fault.CLOSED : inlet ? Fault.INPUT : Fault.OUTPUT, port);
    }
}
