package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Connection geometry is the same for a server hand-off and for the inspection pen.
/// Filtering, drive, capacity and precedence are intentionally still decided at delivery.
public final class ConveyorGeometry {
    private ConveyorGeometry() {}

    public static Slope slope(BlockState state) {
        return state.getValueOrElse(TransportBlock.SLOPE, Slope.FLAT);
    }

    /// A ramp occupies the lower tile. Only this end meets the deck above.
    public static @Nullable Direction raisedEnd(BlockState state) {
        if (!(state.getBlock() instanceof TransportBlock.Belt)) return null;
        return switch (slope(state)) {
            case UP -> TransportBlock.output(state);
            case DOWN -> TransportBlock.output(state).getOpposite();
            case FLAT -> null;
        };
    }

    public static BlockPos outlet(BlockPos pos, Direction output, Slope rise) {
        BlockPos target = pos.relative(output);
        return rise == Slope.UP ? target.above() : target;
    }

    public static boolean splitterInlet(Direction front, Direction flow, boolean liftBelow) {
        return flow == Direction.DOWN || flow == front || flow == Direction.UP && liftBelow;
    }

    public static boolean admits(BlockState receiver, Direction flow, boolean descending, boolean liftBelow) {
        Slope slope = slope(receiver);
        // Side landings are driven only by their paired lift, never by an ordinary belt.
        if (receiver.getBlock() instanceof LandingHeadBlock || descending != (slope == Slope.DOWN)) return false;
        Direction exit = TransportBlock.output(receiver);
        if (receiver.getBlock() instanceof LotGateBlock) return flow == exit || flow == Direction.DOWN;
        if (receiver.getBlock() instanceof PairingDrumBlock)
            return flow.getAxis().isHorizontal() && flow.getAxis() != exit.getAxis();
        if (receiver.getBlock() instanceof TransportBlock.Splitter) return splitterInlet(exit, flow, liftBelow);
        if (flow == Direction.UP && slope == Slope.UP)
            return receiver.getBlock() instanceof TransportBlock.Belt && liftBelow;
        return slope == Slope.FLAT ? exit != flow.getOpposite() : exit == flow;
    }

    /// A box never pushes sideways. Machine lips can hand over from
    /// either flank, but a pull from a box always uses this exact point.
    public static BlockPos inlet(BlockState receiver, BlockPos pos, Direction rear) {
        BlockPos source = pos.relative(rear);
        return slope(receiver) == Slope.DOWN ? source.above() : source;
    }

    public static boolean takesFromMachine(BlockState receiver, BlockPos pos, BlockPos machine, Direction rear) {
        if (receiver.getBlock() instanceof LandingHeadBlock) return false;
        if (receiver.getBlock() instanceof PairingDrumBlock) return false;
        if (inlet(receiver, pos, rear).equals(machine)) return true;
        return receiver.getBlock() instanceof TransportBlock.Belt && slope(receiver) == Slope.FLAT
                && (pos.relative(rear.getClockWise()).equals(machine)
                || pos.relative(rear.getCounterClockWise()).equals(machine));
    }
}
