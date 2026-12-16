package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.TowerHead;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.SurgeTankBlock;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.ReserveGlass;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// The sight glass shares the real free surface of a connected reserve. A wet span
/// is not another extractable tank. No velocity is inferred from the surface.
/// Rebuild the small reciprocal graph on connection changes, not on each delivery.
final class StandingColumn {
    static final int RESERVE = -1;
    private static final float DRY = -1;
    private static final int LIMIT = 2_048;
    private static final int ROOT_LIMIT = 512;
    private static final Direction[] SIDES = Direction.values();
    private static final Comparator<Head> HIGHEST = Comparator.comparingDouble((Head h) -> h.height).reversed();
    private static final Map<BlockPos, Head> SOURCES = new LinkedHashMap<>();
    private static final Map<Object, Span> WET = new LinkedHashMap<>();
    // Include dry crests and the first missing neighbour. A chunk arriving there can complete a line.
    private static final Map<BlockPos, Integer> CHECKED = new HashMap<>();
    private static final LongOpenHashSet CHUNKS = new LongOpenHashSet();
    private static final LinkedHashSet<Line> PENDING = new LinkedHashSet<>();
    private static long checkedAt;
    private static boolean rebuild;

    private StandingColumn() {}

    static final class Span {
        private final BlockPos pos;
        private final AABB bounds;
        private final int ports;
        private final Object key;
        private final Line line;
        private final Span[] exits = new Span[6];
        private float surface = DRY;
        // An upper winding can have a different stationary meniscus on each
        // incline. Neither side spills through until it clears the crest.
        private float rising = DRY, falling = DRY;
        private boolean wet;

        Span(BlockPos pos, Object key, int geometry, Line line) {
            this.key = key;
            this.pos = pos;
            this.bounds = new AABB(pos);
            this.ports = SaddleGlass.connected(geometry, key);
            this.line = line;
        }

        BlockPos pos() { return pos; }
        AABB bounds() { return bounds; }
        int ports() { return ports; }
        Object key() { return key; }
        float surface() { return surface; }
        float rising() { return rising; }
        float falling() { return falling; }
        boolean carried() { return surface > DRY; }
        boolean full() {
            return key instanceof SaddleGlass ? surface >= ReserveGlass.CREST + ReserveGlass.RADIUS
                    : WaterInk.full(ports, surface);
        }
        void drain() { surface = rising = falling = DRY; }
    }

    private static final class Head {
        final BlockPos tank;
        final Direction side;
        double height;
        @Nullable Span start;

        Head(BlockPos tank, Direction side, double height) {
            this.tank = tank;
            this.side = side;
            this.height = height;
        }
    }

    private static final class Line {
        final ArrayList<Span> spans = new ArrayList<>();
        final ArrayList<Head> heads = new ArrayList<>();
        boolean oversize;

        /// Resolve only this component. Higher pressure wins, even when the strongest
        /// head changes between deliveries. A dry crest isolates the two sides.
        void update(Span[] queue) {
            if (oversize) return;
            for (int i = 0; i < spans.size(); i++) spans.get(i).drain();
            if (heads.size() > 1) heads.sort(HIGHEST);
            for (int r = 0; r < heads.size(); r++) {
                var head = heads.get(r);
                Span start = head.start;
                if (start == null || !enter(start, head.side.getOpposite(), head.height)) continue;
                queue[0] = start;
                int count = 1;
                for (int j = 0; j < count; j++) {
                    var cell = queue[j];
                    if (cell.surface <= -ReserveGlass.RADIUS) continue;
                    for (var side : SIDES) {
                        var next = cell.exits[side.ordinal()];
                        if (next == null || side == Direction.UP && cell.surface < .5f) continue;
                        if (enter(next, side.getOpposite(), head.height)) queue[count++] = next;
                    }
                }
            }
            for (int i = 0; i < spans.size(); i++) {
                var cell = spans.get(i);
                boolean visible = cell.surface > DRY || cell.rising > DRY || cell.falling > DRY;
                if (visible == cell.wet) continue;
                cell.wet = visible;
                if (visible) WET.put(cell.key, cell);
                else WET.remove(cell.key);
            }
        }

        private static boolean enter(Span cell, Direction back, double head) {
            if (cell.surface != DRY) return false;
            float h = (float) Math.min(.5, head - cell.pos.getY() - .5);
            if (h <= -.5f || !ReserveGlass.clears(h, false) && back != Direction.DOWN) return false;
            if (cell.key instanceof SaddleGlass && !ReserveGlass.clears(h, true)) {
                if (back.getAxisDirection() == Direction.AxisDirection.NEGATIVE)
                    cell.rising = Math.max(cell.rising, h);
                else cell.falling = Math.max(cell.falling, h);
                return false;
            }
            cell.surface = h;
            return true;
        }
    }

    static void clear() {
        SOURCES.clear();
        WET.clear();
        CHECKED.clear();
        CHUNKS.clear();
        PENDING.clear();
        rebuild = false;
    }

    static void set(BlockPos tank, int face, int amount) {
        if (face < 0 || face >= SIDES.length || amount <= 0) {
            if (SOURCES.remove(tank) != null) {
                if (SOURCES.isEmpty()) clear();
                else rebuild = true;
            }
            return;
        }
        double level = tank.getY() + TowerHead.surface(amount);
        var old = SOURCES.get(tank);
        if (old != null && old.side == SIDES[face]) {
            if (old.height == level) return;
            old.height = level;
            if (old.start != null) PENDING.add(old.start.line);
            return;
        }
        if (old == null && SOURCES.size() >= ROOT_LIMIT) SOURCES.remove(SOURCES.keySet().iterator().next());
        var head = new Head(tank.immutable(), SIDES[face], level);
        SOURCES.put(head.tank, head);
        rebuild = true;
    }

    static void changed(BlockPos pipe) {
        if (!rebuild && CHECKED.containsKey(pipe)) rebuild = true;
    }

    static void changed(ChunkPos chunk) {
        if (!rebuild && CHUNKS.contains(chunk.pack())) rebuild = true;
    }

    /// A returning tank must publish its current charge before it can wet the line again.
    static void unloaded(ChunkPos chunk) {
        if (!rebuild && !CHUNKS.contains(chunk.pack())) return;
        SOURCES.keySet().removeIf(chunk::contains);
        if (SOURCES.isEmpty()) clear();
        else rebuild = true;
    }

    static @Nullable Span at(Object pipe) { return WET.get(pipe); }

    static boolean charged(Level level, long now, BlockPos pipe) {
        sample(level, now);
        return WET.containsKey(pipe);
    }

    private static int read(Level level, BlockPos pos) {
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null) return 0;
        if (state.getBlock() instanceof SurgeTankBlock) return RESERVE;
        return SightGlass.bore(state);
    }

    static Collection<Span> sample(Level level, long now) {
        if (SOURCES.isEmpty() || !rebuild && PENDING.isEmpty() && now >= checkedAt && now-checkedAt < 120)
            return WET.values();
        return sample(now, pos -> read(level, pos));
    }

    static Collection<Span> sample(long now, ToIntFunction<BlockPos> geometry) {
        if (SOURCES.isEmpty()) return WET.values();
        // Rare fallback for terrain changes which did not pass through the client update hook.
        if (!rebuild && (now < checkedAt || now - checkedAt >= 120)) {
            checkedAt = now;
            for (var entry : CHECKED.entrySet()) {
                if (geometry.applyAsInt(entry.getKey()) == entry.getValue()) continue;
                rebuild = true;
                break;
            }
        }
        if (rebuild) {
            rebuild(geometry);
            checkedAt = now;
            rebuild = false;
        }
        if (!PENDING.isEmpty()) {
            Span[] queue = new Span[ProcessWater.PIPE_LIMIT];
            for (var line : PENDING) line.update(queue);
            PENDING.clear();
        }
        return WET.values();
    }

    private static int inspect(ToIntFunction<BlockPos> geometry, BlockPos pos) {
        var previous = CHECKED.get(pos);
        if (previous != null) return previous;
        CHUNKS.add(ChunkPos.pack(pos));
        int ports = geometry.applyAsInt(pos);
        CHECKED.put(pos, ports);
        return ports;
    }

    private static void rebuild(ToIntFunction<BlockPos> geometry) {
        WET.clear();
        CHECKED.clear();
        CHUNKS.clear();
        PENDING.clear();
        var index = new HashMap<Object, Span>();
        for (var head : SOURCES.values()) {
            head.start = null;
            if (inspect(geometry, head.tank) != RESERVE) continue;
            var inlet = head.tank.relative(head.side);
            int mask = inspect(geometry, inlet);
            if (mask <= 0 || (mask & 1 << head.side.getOpposite().ordinal()) == 0) continue;
            Object key = SaddleGlass.key(inlet, mask, head.side);
            Span start = index.get(key);
            if (start == null) {
                if (index.size() >= LIMIT) continue;
                var line = new Line();
                start = new Span(inlet, key, mask, line);
                index.put(key, start);
                line.spans.add(start);
                connect(line, geometry, index);
                if (!line.oversize) PENDING.add(line);
            }
            if (start.line.oversize) continue;
            head.start = start;
            start.line.heads.add(head);
        }
    }

    /// Discovery alternates the legs of a tee. Group straight sleeves once on
    /// rebuild, by cross-section first and position along the run last. The
    /// hydraulic search still starts at the highest head and follows exits.
    private static int sleeveOrder(Span a, Span b) {
        if (a.ports != b.ports) return Integer.compare(a.ports, b.ports);
        int axis = GlassBore.straightAxis(a.ports);
        if (axis < 0) return 0;
        for (int i = 1; i <= 3; i++) {
            var direction = Direction.Axis.VALUES[(axis + i) % 3];
            int order = Integer.compare(a.pos.get(direction), b.pos.get(direction));
            if (order != 0) return order;
        }
        return 0;
    }

    private static void connect(Line line, ToIntFunction<BlockPos> geometry, Map<Object, Span> index) {
        boolean branched = false;
        for (int i = 0; i < line.spans.size(); i++) {
            var cell = line.spans.get(i);
            if (Integer.bitCount(cell.ports) > 2) branched = true;
            for (var side : SIDES) {
                int id = side.ordinal();
                if ((cell.ports & 1 << id) == 0 || cell.exits[id] != null) continue;
                var pos = cell.pos.relative(side);
                int ports = inspect(geometry, pos);
                int back = side.getOpposite().ordinal();
                if (ports <= 0 || (ports & 1 << back) == 0) continue;
                Object key = SaddleGlass.key(pos, ports, side);
                var other = index.get(key);
                // Do not pretend the first 64 spans of a rejected line are a working branch.
                if (other == null && (line.spans.size() >= ProcessWater.PIPE_LIMIT || index.size() >= LIMIT)
                        || other != null && other.line != line) {
                    line.oversize = true;
                    return;
                }
                if (other == null) {
                    other = new Span(pos, key, ports, line);
                    index.put(key, other);
                    line.spans.add(other);
                }
                cell.exits[id] = other;
                other.exits[back] = cell;
            }
        }
        if (branched) line.spans.sort(StandingColumn::sleeveOrder);
    }
}
