package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PrismFlight;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/// Follow one directed ray, never expand a graph. Every loaded glass window
/// remains a real, solid window. Tinted glass and fluids block the optical path.
public record MoonPath(PrismFlight flight, BlockPos stop, Direction incoming, Result result) {
    public enum Result { LINK, COLD, WINDOW, FACE, PRISM, LIMIT, SEND }

    public boolean linked() { return result == Result.LINK; }

    public boolean terminal() {
        return result == Result.SEND || result == Result.LINK;
    }

    /// Segments point *out* from the missing mirror on both sides. Counting
    /// both segment lengths includes the gaps to it, but not its turn charge.
    public boolean joinable(MoonPath other) {
        return terminal() && other.terminal() && !stop.equals(other.stop)
                && flight.distance() + other.flight.distance() <= PrismFlight.RANGE
                && flight.turns() + other.flight.turns() + 1 <= PrismFlight.MIRRORS;
    }

    public static Direction ray(PrismFlight route, int leg) {
        return Direction.from3DDataValue(route.face(leg));
    }

    public static MoonPath follow(Level level, BlockPos source, Direction facing) {
        var cursor = source.mutable();
        Direction ray = facing;
        PrismFlight route = PrismFlight.EMPTY;
        for (int i = 1, run = 1; i <= PrismFlight.RANGE; i++, run++) {
            cursor.move(ray);
            if (run > PrismFlight.LEG)
                return new MoonPath(route, cursor.immutable(), ray, Result.LIMIT);
            if (cursor.equals(source)) return new MoonPath(route, source.immutable(), ray, Result.PRISM);
            var state = level.isInWorldBounds(cursor) && level.getWorldBorder().isWithinBounds(cursor)
                    ? PowerCableBlock.loaded(level, cursor) : null;
            if (state == null) return new MoonPath(route, cursor.immutable(), ray, Result.COLD);
            if (state.isAir() || state.is(Blocks.GLASS)) continue;
            if (state.getBlock() instanceof PrismMirrorBlock) {
                if (state.getBlock() instanceof PrismSelectorBlock && !level.isAreaLoaded(cursor, 2))
                    return new MoonPath(route, cursor.immutable(), ray, Result.COLD);
                var next = PrismMirrorBlock.active(state).exit(ray.getOpposite());
                if (next == null) return new MoonPath(route, cursor.immutable(), ray, Result.PRISM);
                if (route.legs() == PrismFlight.MIRRORS)
                    return new MoonPath(route, cursor.immutable(), ray, Result.LIMIT);
                route = route.extend(ray.get3DDataValue(), run);
                ray = next;
                run = 0;
                continue;
            }
            if (!(state.getBlock() instanceof MoonPostBlock))
                return new MoonPath(route, cursor.immutable(), ray, Result.WINDOW);
            Result result = state.getValue(MoonPostBlock.FACING) != ray.getOpposite() ? Result.FACE
                    : state.getValue(MoonPostBlock.RECEIVING) ? Result.LINK : Result.SEND;
            return new MoonPath(route.extend(ray.get3DDataValue(), run), cursor.immutable(), ray, result);
        }
        return new MoonPath(route, cursor.immutable(), ray, Result.LIMIT);
    }
}
