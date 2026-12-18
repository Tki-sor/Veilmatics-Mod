package io.github.tki_sor.veilmatics.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiPredicate;

/// Exact occupied footprint for a formed wet-processing vessel. Each continuous portion
/// is swept over the installed baths, not its bounding box. Decks at different levels
/// remain independent even if a pipe connects them.
public final class EtchBathPlan {
    public record Cell(int x, int y, int z) implements Comparable<Cell> {
        @Override public int compareTo(Cell other) {
            int byHeight = Integer.compare(y, other.y);
            if (byHeight != 0) return byHeight;
            int byRow = Integer.compare(z, other.z);
            return byRow != 0 ? byRow : Integer.compare(x, other.x);
        }
        Cell step(Side side) { return new Cell(x + side.dx, y, z + side.dz); }
    }

    public enum Side {
        NORTH(0, -1), EAST(1, 0), SOUTH(0, 1), WEST(-1, 0);
        public final int dx, dz;
        Side(int dx, int dz) { this.dx = dx; this.dz = dz; }
        public boolean runsAlongX() { return dz != 0; }
    }

    /// A continuous rim runs along grid line "edge", occupying [from, to) along the
    /// other axis. Its thickness is on the inside of the vessel, including at stair steps.
    public record Rim(Side side, int edge, int from, int to) {
        public int length() { return to - from; }
    }

    /// Exact, disjoint panels. Adjacent co-planar panels share a watertight edge.
    public record Panel(int x0, int z0, int x1, int z1) {
        public int area() { return (x1 - x0) * (z1 - z0); }
    }

    /// Occupied quadrants around a joint. A single quadrant is a convex elbow;
    /// three make a concave elbow. Diagonal contacts are two separate terminations.
    public record Joint(int x, int z, int quadrants) {}

    public record Basin(int index, int y, List<Cell> cells, List<Panel> bottom,
                        List<Rim> rims, List<Joint> elbows) {}

    public record Layout(List<Basin> basins, Map<Cell, Basin> index) {
        public boolean occupies(Cell cell) { return index.containsKey(cell); }
    }

    /// Neighbors must represent real unseparated baths. The predicate is checked both
    /// ways, so a blocked side cannot be bypassed by traversing from the opposite side.
    public static Layout build(Collection<Cell> actual, BiPredicate<Cell, Cell> joined) {
        var unvisited = new TreeSet<>(actual);
        var basins = new ArrayList<Basin>();
        var index = new HashMap<Cell, Basin>();
        while (!unvisited.isEmpty()) {
            var seen = new TreeSet<Cell>();
            var queue = new ArrayDeque<Cell>();
            queue.add(unvisited.pollFirst());
            while (!queue.isEmpty()) {
                var current = queue.removeFirst();
                seen.add(current);
                for (var side : Side.values()) {
                    var other = current.step(side);
                    if (unvisited.contains(other) && joined.test(current, other)
                            && joined.test(other, current) && unvisited.remove(other)) queue.addLast(other);
                }
            }
            var basin = sweep(basins.size(), seen, joined);
            basins.add(basin);
            for (var cell : basin.cells()) index.put(cell, basin);
        }
        return new Layout(List.copyOf(basins), Map.copyOf(index));
    }

    private record Rail(Side side, int edge) {}
    private record Span(int lo, int hi) {}

    private static Basin sweep(int index, TreeSet<Cell> cells, BiPredicate<Cell, Cell> joined) {
        var rows = new TreeMap<Integer, TreeSet<Integer>>();
        var rails = new TreeMap<Rail, TreeSet<Integer>>(Comparator.comparing(Rail::side)
                .thenComparingInt(Rail::edge));
        int y = cells.first().y;
        var footprint = Set.copyOf(cells);
        for (var cell : cells) {
            rows.computeIfAbsent(cell.z, ignored -> new TreeSet<>()).add(cell.x);
            for (var side : Side.values()) {
                var other = cell.step(side);
                if (footprint.contains(other) && joined.test(cell, other) && joined.test(other, cell)) continue;
                int edge = side.runsAlongX() ? cell.z + Math.max(0, side.dz)
                                             : cell.x + Math.max(0, side.dx);
                int along = side.runsAlongX() ? cell.x : cell.z;
                rails.computeIfAbsent(new Rail(side, edge), ignored -> new TreeSet<>()).add(along);
            }
        }

        var bottom = new ArrayList<Panel>();
        var ongoing = new LinkedHashMap<Span, Integer>();
        int lastRow = rows.firstKey() - 1;
        for (var row : rows.entrySet()) {
            int z = row.getKey();
            var spans = spans(row.getValue());
            if (lastRow + 1 != z) {
                for (var p : ongoing.entrySet()) bottom.add(panel(p.getKey(), p.getValue(), lastRow + 1));
                ongoing.clear();
            }
            for (var p : List.copyOf(ongoing.entrySet())) {
                if (!spans.contains(p.getKey())) {
                    bottom.add(panel(p.getKey(), p.getValue(), z));
                    ongoing.remove(p.getKey());
                }
            }
            for (var span : spans) ongoing.putIfAbsent(span, z);
            lastRow = z;
        }
        for (var p : ongoing.entrySet()) bottom.add(panel(p.getKey(), p.getValue(), lastRow + 1));

        var rims = new ArrayList<Rim>();
        var vertices = new TreeSet<Cell>();
        for (var path : rails.entrySet()) for (var span : spans(path.getValue())) {
            var rail = path.getKey();
            rims.add(new Rim(rail.side, rail.edge, span.lo, span.hi));
            vertices.add(rail.side.runsAlongX() ? new Cell(span.lo, y, rail.edge) : new Cell(rail.edge, y, span.lo));
            vertices.add(rail.side.runsAlongX() ? new Cell(span.hi, y, rail.edge) : new Cell(rail.edge, y, span.hi));
        }
        var elbows = new ArrayList<Joint>();
        for (var v : vertices) {
            int q = (footprint.contains(new Cell(v.x - 1, y, v.z - 1)) ? 1 : 0)
                    | (footprint.contains(new Cell(v.x, y, v.z - 1)) ? 2 : 0)
                    | (footprint.contains(new Cell(v.x, y, v.z)) ? 4 : 0)
                    | (footprint.contains(new Cell(v.x - 1, y, v.z)) ? 8 : 0);
            if ((Integer.bitCount(q) & 1) != 0 || q == 5 || q == 10) elbows.add(new Joint(v.x, v.z, q));
        }
        return new Basin(index, y, List.copyOf(cells), List.copyOf(bottom), List.copyOf(rims), List.copyOf(elbows));
    }

    private static Panel panel(Span span, int from, int to) {
        return new Panel(span.lo, from, span.hi, to);
    }

    private static List<Span> spans(TreeSet<Integer> steps) {
        var result = new ArrayList<Span>();
        int lo = steps.first(), next = lo;
        for (int at : steps) {
            if (at != next) {
                result.add(new Span(lo, next));
                lo = at;
            }
            next = at + 1;
        }
        result.add(new Span(lo, next));
        return result;
    }

    private EtchBathPlan() {}
}
