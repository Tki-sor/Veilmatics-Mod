package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Sparse claim map for an assembled machine. Neither the enclosing box nor
/// the space between modules is owned. Geometry is computed on layout changes;
/// production only checks the spans of the station about to move.
public final class PlantEnvelope {
    private static final int CELL_LIMIT = VoxelPlant.PART_LIMIT * 16;
    private static final int SPAN_LIMIT = VoxelPlant.PART_LIMIT * 4;
    private static final int HORIZONTAL_LIMIT = 30_000_000;
    private static final double EPS = 1.0e-6;

    public enum Kind { SOLID, MOTION }
    public enum Reason { OUTSIDE, OFFLINE, MISSING_BODY, OBSTRUCTED, OCCUPIED }

    /// Absolute world coordinates. A repeated work id groups the separate
    /// geometric pieces of a path. allowedParts names only the actual built-in
    /// tray/guide openings through which that piece can travel intentionally.
    public record Span(String id, Kind kind, AABB box, Set<BlockPos> allowedParts) {
        public Span {
            Objects.requireNonNull(id);
            Objects.requireNonNull(kind);
            Objects.requireNonNull(box);
            if (id.isBlank() || !valid(box)) throw new IllegalArgumentException("Invalid plant span");
            if (allowedParts.size() > VoxelPlant.PART_LIMIT) throw new IllegalArgumentException("Too many guide cells");
            allowedParts = allowedParts.stream().map(BlockPos::immutable)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        }

        public Span(String id, Kind kind, AABB box) {
            this(id, kind, box, Set.of());
        }
    }

    public record Port(BlockPos part, Direction face, Component label) {}
    public record Use(boolean part, boolean solid, boolean motion) {
        public boolean free() { return !part && !solid && !motion; }
    }
    public record Conflict(String id, Kind kind, BlockPos pos, Reason reason) {}
    private record Cell(Span span, BlockPos pos, VoxelShape clip, boolean overlapsBelow) {}

    public static final class Plan {
        private final VoxelPlant.Snapshot snapshot;
        private final Map<BlockPos, VoxelPlant.Part> parts;
        private final List<Span> spans;
        private final List<Port> ports;
        private final Map<BlockPos, Integer> mask;
        private final Map<String, List<Cell>> groups;
        private final Map<String, List<Span>> motionByWork;

        private Plan(VoxelPlant.Snapshot snapshot, Collection<Span> spans, Collection<Port> ports) {
            if (spans.size() > SPAN_LIMIT) throw new IllegalArgumentException("Too many mechanical spans");
            this.snapshot = snapshot;
            this.parts = Map.copyOf(snapshot.parts());
            this.spans = List.copyOf(spans);
            this.ports = ports.stream().filter(port -> {
                var part = parts.get(port.part());
                return part != null && part.exposed(port.face());
            }).map(port -> new Port(port.part().immutable(), port.face(), port.label())).distinct().toList();
            Map<BlockPos, Integer> marked = new HashMap<>();
            Map<String, List<Cell>> byWork = new LinkedHashMap<>();
            Map<String, List<Span>> moving = new HashMap<>();
            int remaining = CELL_LIMIT;
            for (var s : this.spans) {
                if (!parts.keySet().containsAll(s.allowedParts())) throw new IllegalArgumentException("Guide is not part of machine");
                var b = s.box();
                int x0 = floor(b.minX), y0 = floor(b.minY), z0 = floor(b.minZ);
                int x1 = ceil(b.maxX), y1 = ceil(b.maxY), z1 = ceil(b.maxZ);
                int nx = x1 - x0, ny = y1 - y0, nz = z1 - z0;
                if (nx > remaining || ny > remaining || nz > remaining || (long) nx * ny * nz > remaining)
                    throw new IllegalArgumentException("Mechanical span exceeds spatial budget");
                remaining -= nx * ny * nz;
                var cells = byWork.computeIfAbsent(s.id(), id -> new ArrayList<>());
                int bit = s.kind() == Kind.SOLID ? 1 : 2;
                if (bit == 2) moving.computeIfAbsent(s.id(), id -> new ArrayList<>()).add(s);
                for (int y = y0; y < y1; y++) for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) {
                    var p = new BlockPos(x, y, z);
                    marked.merge(p, bit, (a, bitMask) -> a | bitMask);
                    double floor = Math.max(0, b.minY - y);
                    var clip = Shapes.box(Math.max(0, b.minX - x), floor, Math.max(0, b.minZ - z),
                        Math.min(1, b.maxX - x), Math.min(1, b.maxY - y), Math.min(1, b.maxZ - z));
                    cells.add(new Cell(s, p, clip, floor < .5));
                }
            }
            this.mask = Map.copyOf(marked);
            byWork.replaceAll((id, cells) -> List.copyOf(cells));
            this.groups = java.util.Collections.unmodifiableMap(byWork);
            moving.replaceAll((id, lines) -> List.copyOf(lines));
            this.motionByWork = Map.copyOf(moving);
        }

        public Map<BlockPos, VoxelPlant.Part> parts() { return parts; }
        public List<Span> spans() { return spans; }
        public List<Port> ports() { return ports; }

        /// Location indexing is coarse for highlighting; collision tests use
        /// the exact clipped volume of every relevant span inside that cell.
        public Use use(BlockPos pos) {
            int flags = mask.getOrDefault(pos, 0);
            return new Use(parts.containsKey(pos), (flags & 1) != 0, (flags & 2) != 0);
        }

        /// First obstruction along the caller-defined ordered path. A station
        /// does not inspect unloaded disjoint stations and does not force-load.
        public @Nullable Conflict check(ServerLevel level, String workId) {
            var cells = groups.get(workId);
            if (cells == null) throw new IllegalArgumentException("Unknown mechanical work site: " + workId);
            Function<BlockPos,@Nullable BlockState> state = p -> PowerCableBlock.loaded(level,p);
            for (var cell : cells) {
                var issue = issue(level,cell,level,state,Map.of());
                if (issue != null) return issue;
            }
            return null;
        }


        /// A player or mob in the next actual stroke also causes a safe stop.
        /// Do not assign an entire machine to one work id: it would stop on
        /// someone walking in an unrelated bay rather than the selected path.
        public @Nullable Conflict checkActive(ServerLevel level, String workId) {
            var fixed = check(level, workId);
            if (fixed != null) return fixed;
            for (var s : motionByWork.getOrDefault(workId, List.of())) {
                var blocked = level.getEntitiesOfClass(LivingEntity.class, s.box(), mob -> mob.isAlive() && !mob.isSpectator());
                if (!blocked.isEmpty()) return conflict(s, blocked.getFirst().blockPosition(), Reason.OCCUPIED);
            }
            return null;
        }

        /// Reuse this formed movement group but check only the geometry of
        /// the next paid slice. Its taller full stroke remains the blueprint
        /// clearance. Neither this slice nor an unconnected station owns its
        /// unused neighboring blocks, and no chunks are pulled in.
        public @Nullable Conflict checkActive(ServerLevel level,String workId,AABB window) {
            var cells = groups.get(workId);
            if (cells == null) throw new IllegalArgumentException("Unknown mechanical work site: " + workId);
            if (!valid(window)) throw new IllegalArgumentException("Invalid mechanical window");
            Function<BlockPos,@Nullable BlockState> state = p -> PowerCableBlock.loaded(level,p);
            for (var cell : cells) {
                if (cell.span().kind()!=Kind.MOTION) continue;
                var p = cell.pos();
                double x0 = Math.max(0,window.minX-p.getX()), y0 = Math.max(0,window.minY-p.getY());
                double z0 = Math.max(0,window.minZ-p.getZ()), x1 = Math.min(1,window.maxX-p.getX());
                double y1 = Math.min(1,window.maxY-p.getY()), z1 = Math.min(1,window.maxZ-p.getZ());
                if (x1-x0<=EPS || y1-y0<=EPS || z1-z0<=EPS) continue;
                var slice = Shapes.joinUnoptimized(cell.clip(),Shapes.box(x0,y0,z0,x1,y1,z1),BooleanOp.AND);
                if (slice.isEmpty()) continue;
                var found = issue(level,new Cell(cell.span(),p,slice,slice.min(Direction.Axis.Y)<.5),level,state,Map.of());
                if (found != null) return found;
            }
            for (var motion : motionByWork.getOrDefault(workId,List.of())) {
                if (!motion.box().intersects(window)) continue;
                var occupied = level.getEntitiesOfClass(LivingEntity.class,motion.box().intersect(window),
                        mob->mob.isAlive()&&!mob.isSpectator());
                if (!occupied.isEmpty()) return conflict(motion,occupied.getFirst().blockPosition(),Reason.OCCUPIED);
            }
            return null;
        }

        /// For explicit preview/diagnosis, not for ticking the whole machine.
        public List<Conflict> inspect(ServerLevel level) {
            return inspect(level,level,p -> PowerCableBlock.loaded(level,p),Map.of());
        }

        /// Check one existing build preview's prospective cells without
        /// installing them or hiding a real nonreplaceable obstruction.
        public List<Conflict> preview(Level level, Function<BlockPos,@Nullable BlockState> proposed) {
            return preview(level,proposed,Map.of());
        }

        /// Extra precisely profiled attachments whose shapes normally live in
        /// a block entity (for example, paid lanes in a proposed cable tray).
        public List<Conflict> preview(Level level, Function<BlockPos,@Nullable BlockState> proposed,
                                      Map<BlockPos,VoxelShape> attachments) {
            var view = new Prospective(level,snapshot,proposed);
            return inspect(level,view,view::sample,attachments);
        }

        private List<Conflict> inspect(Level level,BlockGetter geometry,Function<BlockPos,@Nullable BlockState> state,
                                       Map<BlockPos,VoxelShape> attachments) {
            var issues = new java.util.LinkedHashSet<Conflict>();
            for (var cells : groups.values()) for (var cell : cells) {
                var issue = issue(level,cell,geometry,state,attachments);
                if (issue != null) issues.add(issue);
            }
            return List.copyOf(issues);
        }

        private @Nullable Conflict issue(Level level, Cell cell, BlockGetter geometry,
                                         Function<BlockPos,@Nullable BlockState> state,Map<BlockPos,VoxelShape> attachments) {
            var p = cell.pos();
            var s = cell.span();
            if (level.isOutsideBuildHeight(p)) return conflict(s, p, Reason.OUTSIDE);
            var actual = state.apply(p);
            if (actual == null) return conflict(s, p, Reason.OFFLINE);
            var part = parts.get(p);
            boolean same = part != null && actual.getBlock() == part.state().getBlock()
                && actual.getBlock() instanceof VoxelPlantBlock host && !host.shapeChanged(part.state(), actual);
            var collision = collision(actual,geometry,p,attachments);
            var core = cell.clip();
            if (s.kind() == Kind.SOLID) {
                // A permanent mesh may not invent invisible support or a
                // non-colliding body. The real material has to fill this claim.
                if (!same || Shapes.joinIsNotEmpty(core, collision, BooleanOp.ONLY_FIRST))
                    return conflict(s, p, Reason.MISSING_BODY);
                return null;
            }
            if (!(same && s.allowedParts().contains(p)) && Shapes.joinIsNotEmpty(core, collision, BooleanOp.AND))
                return conflict(s, p, Reason.OBSTRUCTED);
            // Vanilla fences/walls can extend half a block above their own
            // cell. A rail moving through that upper cell cannot ignore them.
            if (cell.overlapsBelow() && !level.isOutsideBuildHeight(p.below())) {
                var below = p.below();
                var floor = state.apply(below);
                var own = parts.get(below);
                if (floor != null
                    && !(own != null && floor.getBlock() == own.state().getBlock() && floor.getBlock() instanceof VoxelPlantBlock host
                        && !host.shapeChanged(own.state(), floor) && s.allowedParts().contains(below))
                    && Shapes.joinIsNotEmpty(core, collision(floor,geometry,below,attachments).move(0, -1, 0), BooleanOp.AND))
                    return conflict(s, below, Reason.OBSTRUCTED);
            }
            return null;
        }
    }

    private record Prospective(Level level, VoxelPlant.Snapshot snapshot,
                               Function<BlockPos,@Nullable BlockState> proposed) implements BlockGetter {
        @Nullable BlockState sample(BlockPos pos) {
            var current = PowerCableBlock.loaded(level,pos);
            if (current == null) return null;
            var replacement = proposed.apply(pos);
            if (replacement == null || !replacement.is(current.getBlock()) && !current.canBeReplaced()) return current;
            var part = snapshot.parts().get(pos);
            return part != null && replacement.getBlock() instanceof VoxelPlantBlock
                ? VoxelPlant.projected(snapshot,part,replacement) : replacement;
        }
        @Override public BlockState getBlockState(BlockPos pos) {
            var state = sample(pos);
            return state == null ? Blocks.AIR.defaultBlockState() : state;
        }
        @Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
        @Override public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            var live = PowerCableBlock.loaded(level,pos);
            var drawn = sample(pos);
            return live != null && drawn != null && drawn.is(live.getBlock()) ? level.getBlockEntity(pos) : null;
        }
        @Override public int getHeight() { return level.getHeight(); }
        @Override public int getMinY() { return level.getMinY(); }
    }

    /// Unformed authored designs may supply their known open interfaces. The
    /// default reads the same directional layout ports as the actual block.
    public static Plan plan(VoxelPlant.Snapshot snapshot, Collection<Span> spans) {
        return plan(snapshot, spans, ports(null, snapshot));
    }

    /// Include configured real faces (for example, two compatible services on
    /// one physical fitting) without installing an independent port inventory.
    public static Plan plan(VoxelPlant.Snapshot snapshot, Collection<Span> spans, Collection<Port> ports) {
        return new Plan(snapshot, spans, ports);
    }

    public static Plan plan(ServerLevel level, VoxelPlant.Snapshot snapshot, Collection<Span> spans) {
        return plan(snapshot, spans, ports(level, snapshot));
    }

    private static List<Port> ports(@Nullable ServerLevel level, VoxelPlant.Snapshot snapshot) {
        var result = new ArrayList<Port>();
        for (var member : snapshot.parts().values()) {
            if (!(member.state().getBlock() instanceof VoxelPlantBlock block)) continue;
            var marker = level == null ? block.layoutPort(member.state()) : block.layoutPort(level, member.pos(), member.state());
            if (marker != null) result.add(new Port(member.pos(), marker.face(), marker.label()));
        }
        return result;
    }

    private static VoxelShape collision(BlockState state,BlockGetter view,BlockPos p,Map<BlockPos,VoxelShape> attachments) {
        var body=state.getCollisionShape(view,p);
        var attached=attachments.get(p);
        return attached==null?body:Shapes.or(body,attached);
    }

    private static Conflict conflict(Span span, BlockPos pos, Reason reason) {
        return new Conflict(span.id(), span.kind(), pos, reason);
    }

    private static boolean valid(AABB b) {
        return finite(b.minX, b.maxX) && finite(b.minY, b.maxY) && finite(b.minZ, b.maxZ)
            && b.maxX - b.minX > EPS && b.maxY - b.minY > EPS && b.maxZ - b.minZ > EPS;
    }

    private static boolean finite(double low, double high) {
        return Double.isFinite(low) && Double.isFinite(high) && low >= -HORIZONTAL_LIMIT && high <= HORIZONTAL_LIMIT;
    }

    private static int floor(double value) { return (int) Math.floor(value); }
    private static int ceil(double value) { return (int) Math.ceil(value); }
    private PlantEnvelope() {}
}
