package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.simulation.TankLink.MAX_DROP;
import static io.github.tki_sor.veilmatics.simulation.TankLink.MAX_SPAN;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Bounded geometry of an equalizer. Only block fittings are inspected.
/// A sound line here says nothing about available water, loaded capacity,
/// reserves, permits or redstone: those are checked at the server stroke.
public record EqualizerRoute(BlockPos pipe, @Nullable Direction along, End first, End second,
                             Fault fault, @Nullable BlockPos obstruction) {
    public enum Fault { NONE, PIPE, CROSS, ELBOW, TANK, RISER, LEVEL, SPAN, DUPLICATE, UNLOADED }
    public record End(BlockPos pos, Fault fault) {
        public boolean found() { return fault == Fault.NONE; }
    }

    public boolean joined() { return fault == Fault.NONE; }
    public int span() { return first.pos.distManhattan(second.pos); }
    public int drop() { return first.pos.getY() - pipe.getY(); }

    private static EqualizerRoute missing(BlockPos at, Fault error) {
        var end = new End(at, error);
        return new EqualizerRoute(at, null, end, end, error, at);
    }

    private static @Nullable BlockState read(Level level, BlockPos pos) {
        if (level instanceof ServerLevel server) return EqualizingValveBlock.active(server, pos);
        return level.isInWorldBounds(pos) ? PowerCableBlock.loaded(level, pos) : null;
    }

    /// A tee may have a secondary consumer. Only its straight leg is
    /// eligible; four-way crossings have no unambiguous pair of tanks.
    public static EqualizerRoute survey(Level level, BlockPos clip, Direction mount) {
        var pipe = clip.relative(mount);
        var tile = read(level, pipe);
        if (tile == null) return missing(pipe, Fault.UNLOADED);
        if (!(tile.getBlock() instanceof FluidPipeBlock)) return missing(pipe, Fault.PIPE);
        boolean x = EqualizingValveBlock.bore(tile, Direction.WEST, Direction.EAST);
        boolean z = EqualizingValveBlock.bore(tile, Direction.NORTH, Direction.SOUTH);
        if (x && z) return missing(pipe, Fault.CROSS);
        Direction along = x ? Direction.EAST : Direction.SOUTH;
        if (!x && !z || along.getAxis() == mount.getAxis() || EqualizingValveBlock.through(tile, Direction.UP))
            return missing(pipe, Fault.ELBOW);

        var a = scan(level, pipe, along.getOpposite());
        var b = scan(level, pipe, along);
        if (!a.found() || !b.found()) {
            var bad = !a.found() ? a : b;
            return new EqualizerRoute(pipe, along, a, b, bad.fault, bad.pos);
        }
        if (a.pos.getY() != b.pos.getY()) return new EqualizerRoute(pipe, along, a, b, Fault.LEVEL, null);
        int width = a.pos.distManhattan(b.pos);
        if (width > MAX_SPAN) return new EqualizerRoute(pipe, along, a, b, Fault.SPAN, null);

        // Only one valve is allowed. A chunk border is not a second valve;
        // defer the stroke instead of claiming a duplicate or pumping twice.
        var start = a.pos.atY(pipe.getY());
        for (int i = 1; i < width; i++) {
            var at = start.relative(along, i);
            for (Direction face : FluidPipeBlock.SIDES) {
                if (face.getAxis() == along.getAxis()) continue;
                var next = at.relative(face);
                if (next.equals(clip) || !level.isInWorldBounds(next)) continue;
                var state = PowerCableBlock.loaded(level, next);
                if (state == null) return new EqualizerRoute(pipe, along, a, b, Fault.UNLOADED, next);
                if (state.getBlock() instanceof EqualizingValveBlock &&
                        state.getValue(EqualizingValveBlock.FACING) == face.getOpposite())
                    return new EqualizerRoute(pipe, along, a, b, Fault.DUPLICATE, next);
            }
        }
        return new EqualizerRoute(pipe, along, a, b, Fault.NONE, null);
    }

    /// Follow the actual horizontal joint, then the first upturn. Never
    /// improvise a continuation through a tank, corner or closed coupling.
    private static End scan(Level level, BlockPos at, Direction along) {
        Direction back = along.getOpposite();
        for (int i = 1; i < MAX_SPAN; i++) {
            at = at.relative(along);
            var tile = read(level, at);
            if (tile == null) return new End(at, Fault.UNLOADED);
            if (tile.getBlock() instanceof SurgeTankBlock) return new End(at, Fault.NONE);
            if (!EqualizingValveBlock.through(tile, back)) return new End(at, Fault.TANK);
            if (EqualizingValveBlock.through(tile, Direction.UP)) {
                for (int h = 1; h <= MAX_DROP; h++) {
                    var next = at.above(h);
                    var above = read(level, next);
                    if (above == null) return new End(next, Fault.UNLOADED);
                    if (above.getBlock() instanceof SurgeTankBlock) return new End(next, Fault.NONE);
                    if (!EqualizingValveBlock.bore(above, Direction.DOWN, Direction.UP))
                        return new End(next, Fault.RISER);
                }
                return new End(at.above(MAX_DROP), Fault.RISER);
            }
            if (!EqualizingValveBlock.through(tile, along)) return new End(at, Fault.TANK);
        }
        return new End(at, Fault.SPAN);
    }
}
