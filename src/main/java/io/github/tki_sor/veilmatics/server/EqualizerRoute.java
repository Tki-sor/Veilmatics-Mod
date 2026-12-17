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
        var line = Conduits.is(tile) ? Conduits.find(level, pipe, LoomGauge.id(level, pipe, mount.getOpposite())) : null;
        if (line == null && !(tile.getBlock() instanceof FluidPipeBlock)) return missing(pipe, Fault.PIPE);
        boolean x = through(tile, line, Direction.WEST) && through(tile, line, Direction.EAST);
        boolean z = through(tile, line, Direction.NORTH) && through(tile, line, Direction.SOUTH);
        if (x && z) return missing(pipe, Fault.CROSS);
        Direction along = x ? Direction.EAST : Direction.SOUTH;
        if (!x && !z || along.getAxis() == mount.getAxis() || through(tile, line, Direction.UP))
            return missing(pipe, Fault.ELBOW);

        int[] clips = new int[2 * MAX_SPAN + 1];
        clips[MAX_SPAN] = line == null ? 0 : line.id();
        var a = scan(level, pipe, along.getOpposite(), line, clips, -1);
        var b = scan(level, pipe, along, line, clips, 1);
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
            int id = clips[MAX_SPAN - pipe.distManhattan(start) + i];
            for (Direction face : FluidPipeBlock.SIDES) {
                if (face.getAxis() == along.getAxis()) continue;
                var next = at.relative(face);
                if (next.equals(clip) || !level.isInWorldBounds(next)) continue;
                var state = PowerCableBlock.loaded(level, next);
                if (state == null) return new EqualizerRoute(pipe, along, a, b, Fault.UNLOADED, next);
                if (state.getBlock() instanceof EqualizingValveBlock &&
                        state.getValue(EqualizingValveBlock.FACING) == face.getOpposite()
                        && (id == 0 || LoomGauge.id(level, at, face) == id))
                    return new EqualizerRoute(pipe, along, a, b, Fault.DUPLICATE, next);
            }
        }
        return new EqualizerRoute(pipe, along, a, b, Fault.NONE, null);
    }

    /// Follow the actual horizontal joint, then the first upturn. Never
    /// improvise a continuation through a tank, corner or closed coupling.
    private static End scan(Level level, BlockPos at, Direction along, @Nullable LoomPart line,
                            int[] clips, int sign) {
        Direction back = along.getOpposite();
        for (int i = 1; i < MAX_SPAN; i++) {
            var prev = at;
            at = at.relative(along);
            var tile = read(level, at);
            if (tile == null) return new End(at, Fault.UNLOADED);
            int id = handoff(level, prev, line, along, tile);
            if (id < 0) return new End(at, Fault.TANK);
            if (tank(tile, back)) return new End(at, Fault.NONE);
            line = id == 0 ? null : Conduits.find(level, at, id);
            if (!through(tile, line, back)) return new End(at, Fault.TANK);
            clips[MAX_SPAN + sign * i] = id;
            if (through(tile, line, Direction.UP)) {
                for (int h = 1; h <= MAX_DROP; h++) {
                    var next = at.above(h);
                    var above = read(level, next);
                    if (above == null) return new End(next, Fault.UNLOADED);
                    id = handoff(level, next.below(), line, Direction.UP, above);
                    if (id < 0) return new End(next, Fault.RISER);
                    if (tank(above, Direction.DOWN)) return new End(next, Fault.NONE);
                    line = id == 0 ? null : Conduits.find(level, next, id);
                    if (!through(above, line, Direction.DOWN) || !through(above, line, Direction.UP))
                        return new End(next, Fault.RISER);
                }
                return new End(at.above(MAX_DROP), Fault.RISER);
            }
            if (!through(tile, line, along)) return new End(at, Fault.TANK);
        }
        return new End(at, Fault.SPAN);
    }

    private static boolean tank(BlockState tile, Direction side) {
        return tile.getBlock() instanceof SurgeTankBlock
                || tile.getBlock() instanceof CisternValveBlock && tile.getValue(CisternValveBlock.FACING) == side;
    }

    private static boolean through(BlockState tile, @Nullable LoomPart line, Direction side) {
        return line == null ? EqualizingValveBlock.through(tile, side) : line.open(side);
    }

    /// The survey sees the physical bore, not which side currently has head.
    /// Only the paid stroke may traverse a one-way fitting in its open direction.
    static int handoff(Level level, BlockPos from, @Nullable LoomPart previous, Direction travel, BlockState next) {
        if (previous != null) return LoomLinks.mate(level, from, previous, travel);
        if (!Conduits.is(next)) return 0;
        return LoomLinks.into(level, from, LoomPart.Kind.WATER, travel);
    }
}
