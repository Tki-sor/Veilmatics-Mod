package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.SurgeTankBlock;
import io.github.tki_sor.veilmatics.simulation.ReserveGlass;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.phys.AABB;

/// The sight glass shares the real free surface of a connected reserve. A wet span
/// is not another extractable tank. No velocity is inferred from the surface.
final class StandingColumn {
    private static final int LIMIT = 2_048;
    private static final int LENGTH = 64;
    private static final int ROOT_LIMIT = 512;
    private static final Direction[] SIDES = Direction.values();
    private static final Map<BlockPos, Head> SOURCES = new LinkedHashMap<>();
    private static final Map<BlockPos, Span> WET = new HashMap<>();
    private static long sampledAt = Long.MIN_VALUE;
    private static boolean dirty;

    private StandingColumn() {}
    record Span(BlockPos pos, AABB bounds, int ports, float surface) {}
    private record Head(BlockPos tank, Direction side, double height) {}
    private record Step(BlockPos pos, Direction back, int depth) {}

    static void clear() {
        SOURCES.clear();
        WET.clear();
        dirty = false;
        sampledAt = Long.MIN_VALUE;
    }

    static void set(BlockPos tank, int face, int amount) {
        if (face < 0 || face >= SIDES.length || amount <= 0) {
            dirty |= SOURCES.remove(tank) != null;
            return;
        }
        if (!SOURCES.containsKey(tank) && SOURCES.size() >= ROOT_LIMIT)
            SOURCES.remove(SOURCES.keySet().iterator().next());
        double level = tank.getY() + ReserveGlass.surface(amount);
        var head = new Head(tank.immutable(), SIDES[face], level);
        dirty |= !head.equals(SOURCES.put(head.tank(), head));
    }

    /// A change can affect the upper wet limit even outside the camera. Sources
    /// already mark themselves dirty; ordinary pipe and chunk changes are coalesced.
    static void changed() {
        if (!SOURCES.isEmpty() || !WET.isEmpty()) dirty = true;
    }

    static boolean charged(Level level, long now, BlockPos pipe) {
        sample(level, now);
        return WET.containsKey(pipe);
    }

    static java.util.Collection<Span> sample(Level level, long now) {
        if (SOURCES.isEmpty() && WET.isEmpty()) return List.of();
        // The long fallback is only for missed third-party terrain replacements.
        if (!dirty && sampledAt != Long.MIN_VALUE && now >= sampledAt && now - sampledAt < 120)
            return WET.values();
        sampledAt = now;
        dirty = false;
        WET.clear();
        if (SOURCES.isEmpty()) return List.of();
        // Flood from the highest head first. Water can rise only to that surface, never over a dry crest.
        var heads = SOURCES.values().toArray(Head[]::new);
        java.util.Arrays.sort(heads, Comparator.comparingDouble(Head::height).reversed());
        var todo = new ArrayDeque<Step>();
        for (var source : heads) {
            if (WET.size() >= LIMIT) break;
            var tank = source.tank();
            if (!level.hasChunkAt(tank) || !(level.getBlockState(tank).getBlock() instanceof SurgeTankBlock)) continue;
            todo.clear();
            todo.add(new Step(tank.relative(source.side()), source.side().getOpposite(), 1));
            int touched = 0;
            while (!todo.isEmpty() && touched < LENGTH && WET.size() < LIMIT) {
                var step = todo.removeFirst();
                var pos = step.pos();
                if (WET.containsKey(pos) || !level.hasChunkAt(pos)) continue;
                var state = level.getBlockState(pos);
                if (!(state.getBlock() instanceof FluidPipeBlock)
                        || !state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(step.back()))) continue;
                float height = (float) Math.min(.5, source.height() - pos.getY() - .5);
                if (height <= -.5f || height <= -ReserveGlass.RADIUS && step.back() != Direction.DOWN) continue;
                int ports = 0;
                for (var side : SIDES) {
                    if (!state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) continue;
                    ports |= 1 << side.ordinal();
                    if (side == step.back() || step.depth() == LENGTH || height <= -ReserveGlass.RADIUS
                            || side == Direction.UP && height < .5f) continue;
                    var next = pos.relative(side);
                    if (!WET.containsKey(next)) todo.addLast(new Step(next, side.getOpposite(), step.depth()+1));
                }
                WET.put(pos, new Span(pos, new AABB(pos), ports, height));
                touched++;
            }
        }
        return WET.values();
    }
}
