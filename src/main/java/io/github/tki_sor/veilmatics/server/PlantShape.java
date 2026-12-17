package io.github.tki_sor.veilmatics.server;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

/// A plant occupies just the connected parts, not their rectangular envelope.
/// Installation, dismantling and reorientation call changed; switching a work
/// light does not. Query on the level thread, not inside a chunk mesher.
public final class PlantShape {
    public enum Status { READY, EMPTY, UNBOUND, CONFLICT, UNLOADED, TOO_LARGE }

    /// Test an undirected joint exactly the same way starting at either end.
    /// A core is always first. Between two parts, the lower coordinate is first.
    @FunctionalInterface
    public interface Port {
        boolean test(BlockState from, Direction face, BlockState to);
    }

    public record View(Status status, @Nullable BlockPos owner, List<BlockPos> parts) {
        public boolean active() { return status == Status.READY; }
    }

    private static final Direction[] SIDES = Direction.values();
    private final Map<Level, Index> worlds = Collections.synchronizedMap(new WeakHashMap<>());
    private final Predicate<BlockState> core, member;
    private final Port join;
    private final int limit, reach;

    /// Limit counts attachments, reach is measured per axis from the core.
    public PlantShape(int limit, int reach, Predicate<BlockState> core, Predicate<BlockState> member, Port join) {
        if (limit < 1 || reach < 1) throw new IllegalArgumentException("positive module bounds required");
        this.limit = limit;
        this.reach = reach;
        this.core = core;
        this.member = member;
        this.join = join;
    }

    public void changed(Level level, BlockPos pos) {
        var cache = worlds.get(level);
        if (cache == null) return;
        cache.drop(pos);
        for (var side : SIDES) cache.drop(pos.relative(side));
    }

    public View read(Level level, BlockPos start) {
        var cache = worlds.computeIfAbsent(level, ignored -> new Index());
        var known = cache.at.get(start);
        if (known != null) {
            if (known.current(level)) {
                cache.recent.addLast(known);
                return known.view;
            }
            cache.drop(start);
        }
        var scan = new Scan();
        var seed = start.immutable();
        View view = discover(seed, p -> level.isInWorldBounds(p) ? scan.sample(level, p) : null, scan);
        // Incomplete walks must never claim the rest of an oversized network.
        if (view.status == Status.TOO_LARGE || scan.cells.isEmpty()) return view;
        scan.view = view;
        if (cache.recent.size() >= 256) cache.drop(cache.recent.getFirst().cells.getFirst());
        for (var pos : scan.cells) cache.drop(pos);
        cache.recent.add(scan);
        for (var pos : scan.cells) cache.at.put(pos, scan);
        return view;
    }

    private static final class Index {
        final Map<BlockPos, Scan> at = new HashMap<>();
        final LinkedHashSet<Scan> recent = new LinkedHashSet<>();

        void drop(BlockPos pos) {
            var old = at.get(pos);
            if (old == null) return;
            recent.remove(old);
            for (var cell : old.cells) at.remove(cell, old);
        }
    }

    private record Region(int x, int z, boolean loaded, WeakReference<LevelChunk> chunk) {
        boolean current(Level level) {
            var here = level.getChunkSource().getChunkNow(x, z);
            return loaded ? here != null && here == chunk.get() : here == null;
        }
    }

    private static final class Scan {
        final Map<Long, Region> chunks = new HashMap<>();
        final List<BlockPos> cells = new ArrayList<>();
        View view;
        boolean missing;

        @Nullable BlockState sample(Level level, BlockPos pos) {
            int x = SectionPos.blockToSectionCoord(pos.getX()), z = SectionPos.blockToSectionCoord(pos.getZ());
            var region = chunks.computeIfAbsent(ChunkPos.pack(x, z), ignored -> {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                return new Region(x, z, chunk != null, new WeakReference<>(chunk));
            });
            var chunk = region.chunk.get();
            if (chunk == null) missing = true;
            return chunk == null ? null : chunk.getBlockState(pos);
        }

        boolean current(Level level) {
            // A chunk can unload and return between reads. Check identity, not
            // just a loaded bit; never keep its world alive through this cache.
            for (var region : chunks.values()) if (!region.current(level)) return false;
            return true;
        }
    }

    /// Rebuild a proposed module with the same joints, limits and owner
    /// checks as a live machine. An omitted block is open space in a plan;
    /// it is never looked up in the source world or remembered as a cache hit.
    View plan(BlockPos seed, Function<BlockPos, @Nullable BlockState> stateAt) {
        return discover(seed.immutable(), stateAt, null);
    }

    private View discover(BlockPos seed, Function<BlockPos, @Nullable BlockState> stateAt, @Nullable Scan scan) {
        var first = stateAt.apply(seed);
        if (first == null) return new View(scan == null ? Status.UNBOUND : Status.UNLOADED, null, List.of());
        if (!core.test(first) && !member.test(first)) return new View(Status.UNBOUND, null, List.of());

        var known = new HashMap<BlockPos, BlockState>();
        var todo = new ArrayDeque<BlockPos>();
        var parts = new ArrayList<BlockPos>();
        BlockPos root = null;
        boolean conflict = false;
        todo.add(seed);
        known.put(seed, first);
        int members = core.test(first) ? 0 : 1;
        while (!todo.isEmpty()) {
            var pos = todo.removeFirst();
            var state = known.get(pos);
            if (scan != null) scan.cells.add(pos);
            boolean primary = core.test(state);
            if (primary) {
                if (root != null) conflict = true;
                root = pos;
            } else {
                parts.add(pos);
            }
            for (var side : SIDES) {
                var next = pos.relative(side);
                if (known.containsKey(next)) continue;
                var other = stateAt.apply(next);
                if (other == null) continue;
                boolean main = core.test(other);
                if (main ? primary : !member.test(other)) continue;
                boolean reverse = main || !primary && pos.compareTo(next) > 0;
                if (!(reverse ? join.test(other, side.getOpposite(), state) : join.test(state, side, other))) continue;
                if (!main && ++members > limit) return new View(Status.TOO_LARGE, null, List.of());
                known.put(next, other);
                todo.addLast(next);
            }
        }
        if (scan != null && scan.missing) return new View(Status.UNLOADED, null, List.of());
        if (conflict) return new View(Status.CONFLICT, null, List.of());
        if (root == null) return new View(Status.UNBOUND, null, List.of());
        for (var p : parts) {
            if (Math.abs(p.getX() - root.getX()) > reach || Math.abs(p.getZ() - root.getZ()) > reach
                    || Math.abs(p.getY() - root.getY()) > reach) return new View(Status.TOO_LARGE, root, List.of());
        }
        parts.sort(Comparator.naturalOrder());
        return new View(parts.isEmpty() ? Status.EMPTY : Status.READY, root, List.copyOf(parts));
    }
}
