package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/// Connection geometry is the same for a server hand-off and for the inspection pen.
/// Filtering, drive, capacity and precedence are intentionally still decided at delivery.
public final class ConveyorGeometry {
    private ConveyorGeometry() {}

    public static Slope slope(BlockState state) {
        return state.getValueOrElse(TransportBlock.SLOPE, Slope.FLAT);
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
        if (descending != (slope == Slope.DOWN)) return false;
        Direction exit = TransportBlock.output(receiver);
        if (receiver.getBlock() instanceof TransportBlock.Splitter) return splitterInlet(exit, flow, liftBelow);
        if (flow == Direction.UP && slope == Slope.UP)
            return receiver.getBlock() instanceof TransportBlock.Belt && liftBelow;
        return slope == Slope.FLAT ? exit != flow.getOpposite() : exit == flow;
    }

    public static boolean takesFromMachine(BlockState receiver, BlockPos pos, BlockPos machine, Direction rear) {
        BlockPos source = pos.relative(rear);
        Slope slope = slope(receiver);
        if (slope == Slope.DOWN) source = source.above();
        if (source.equals(machine)) return true;
        return receiver.getBlock() instanceof TransportBlock.Belt && slope == Slope.FLAT
                && (pos.relative(rear.getClockWise()).equals(machine)
                || pos.relative(rear.getCounterClockWise()).equals(machine));
    }
}
