package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/// Orthogonal wiring for the research desk. Solved once in drawing coordinates,
/// independently of screen scale, selected technology, progress and item models.
final class TechnologyLoom {
    static final int PITCH = 126, STEP = 90;
    record Pin(String id, int x, int y, List<String> inputs) {}
    record Path(String source, String destination, int channel, int bypass, int rail,
                int inlet, boolean junction, boolean tap, boolean split) {}

    private record Run(int first, int end, int y) {}
    private record Contact(String from, String to, int inlet) {}
    private static final int DIRECT = Integer.MAX_VALUE;

    /// A vertical bus belongs to one source, not one prerequisite line.
    /// Placing a to the left of b makes its riser cross b's incoming line
    /// and b's riser cross a's outlet stubs. No other intersections depend
    /// on their relative order. This keeps ordering local to each gap.
    private static final class Bus {
        final int entry;
        int top, bottom, x, lane;
        final List<Integer> outlets = new ArrayList<>();

        Bus(int y) {
            entry = top = bottom = y;
        }

        void add(int y) {
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
            outlets.add(y);
        }

        int spans(int y) {
            return y <= top || y >= bottom ? 0 : 1;
        }

        int before(Bus right) {
            int score = spans(right.entry);
            for (int y : outlets) score += right.spans(y);
            return score;
        }

        boolean split() {
            return (top < entry ? 1 : 0) + (bottom > entry ? 1 : 0) + (outlets.contains(entry) ? 1 : 0) > 1;
        }
    }

    private static final class Gap {
        private final Map<String, Bus> buses = new LinkedHashMap<>();

        void add(String id, int entry, int end) {
            buses.computeIfAbsent(id, ignored -> new Bus(entry)).add(end);
        }

        void assign(int column) {
            // Stable minimum-cost insertion, not a pairwise comparator: the
            // preference "passes to the left of" need not be transitive.
            var lines = new ArrayList<Bus>();
            for (var next : buses.values()) {
                if (next.top == next.bottom) {
                    next.x = column - PITCH / 2;
                    continue;
                }
                int slot = lines.size(), delta = 0, best = 0;
                for (int i = lines.size() - 1; i >= 0; --i) {
                    var earlier = lines.get(i);
                    delta += next.before(earlier) - earlier.before(next);
                    if (delta < best) { best = delta; slot = i; }
                }
                lines.add(slot, next);
            }
            // Two runs with disjoint vertical extents can share a lane.
            // Keep the chosen left-to-right order only where the buses meet;
            // otherwise tall catalogues needlessly squeeze every riser.
            int last = 0;
            for (int i = 0; i < lines.size(); i++) {
                Bus bus = lines.get(i);
                for (int j = 0; j < i; j++) {
                    Bus other = lines.get(j);
                    if (other.bottom+5 >= bus.top && bus.bottom+5 >= other.top)
                        bus.lane = Math.max(bus.lane,other.lane+1);
                }
                last = Math.max(last,bus.lane);
            }
            double interval = Math.min(13., 40. / Math.max(1,last));
            for (Bus bus:lines)
                bus.x = column - PITCH / 2 + (int)Math.round(interval * (bus.lane-.5*last));
        }
    }

    private static Run route(Pin source, List<Pin> sinks, List<Integer> row, List<Run> others) {
        int end = source.x;
        for (var pin : sinks) end = Math.max(end, pin.x);
        int first = DIRECT;
        for (int x : row)
            if (x > source.x && x < end) first = Math.min(first, x);
        if (first == DIRECT) return new Run(DIRECT, end, source.y);

        // Bypass occupied cells through a free strip above or below. Adjacent
        // rows can choose the very same strip, so reserve its full interval.
        int rail = source.y, best = Integer.MAX_VALUE;
        // Leave 48 units under the previous row for its captions, 30
        // above the next row for major rims. Never route through a label.
        for (int center : new int[]{source.y + STEP - 36, source.y - 36}) {
            for (int offset : new int[]{0, -6, 6}) {
                int y = center + offset;
                int score = Math.abs(offset) * 12 + Math.abs(y - source.y);
                for (var pin : sinks)
                    if (pin.x > first) score += Math.abs(y - pin.y);
                for (var run : others)
                    if (run.first <= end && first <= run.end && Math.abs(y - run.y) < 6)
                        score += 100_000;
                if (score < best) { best = score; rail = y; }
            }
        }
        var result = new Run(first, end, rail);
        others.add(result);
        return result;
    }

    private static int entry(Pin source, Run run, int x) {
        return run.first < x ? run.y : source.y;
    }

    private static int inlet(int count, int i, int y, int target) {
        if (count == 1) return 0;
        if (count == 2) {
            if (y == target) return 0;
            if (y < target) return i == 0 ? -10 : 0;
            return i == 1 ? 10 : 0;
        }
        return (int)Math.round(22. * i / (count - 1)) - 11;
    }

    static List<Path> weave(List<Pin> pins) {
        var table = new HashMap<String, Pin>();
        var rows = new HashMap<Integer, List<Integer>>();
        var exits = new LinkedHashMap<String, List<Pin>>();
        for (var pin : pins) {
            table.put(pin.id, pin);
            rows.computeIfAbsent(pin.y, k -> new ArrayList<>()).add(pin.x);
            for (var name : pin.inputs) exits.computeIfAbsent(name, k -> new ArrayList<>()).add(pin);
        }

        var detours = new HashMap<String, Run>();
        var used = new ArrayList<Run>();
        var gaps = new HashMap<Integer, Gap>();
        exits.forEach((id, sinks) -> {
            var from = table.get(id);
            var run = route(from, sinks, rows.get(from.y), used);
            detours.put(id, run);
            if (run.first != DIRECT)
                gaps.computeIfAbsent(run.first, k -> new Gap()).add(id, from.y, run.y);
        });
        var contacts = new ArrayList<Contact>();
        for (var to : pins) {
            var inputs = new ArrayList<>(to.inputs);
            inputs.sort(Comparator.comparingInt(id -> entry(table.get(id), detours.get(id), to.x)));
            for (int i = 0; i < inputs.size(); i++) {
                String id = inputs.get(i);
                int y = entry(table.get(id), detours.get(id), to.x);
                int port = inlet(inputs.size(), i, y, to.y);
                gaps.computeIfAbsent(to.x, k -> new Gap()).add(id, y, to.y + port);
                contacts.add(new Contact(id, to.id, port));
            }
        }
        gaps.forEach((column, gap) -> gap.assign(column));

        var paths = new ArrayList<Path>(contacts.size());
        for (var c : contacts) {
            var to = table.get(c.to);
            var run = detours.get(c.from);
            var trunk = gaps.get(to.x).buses.get(c.from);
            var stem = run.first < to.x ? gaps.get(run.first).buses.get(c.from) : null;
            int y = to.y + c.inlet;
            boolean more = to.x < run.end && to.x != run.first;
            boolean split = trunk.split() || more && trunk.entry != y;
            paths.add(new Path(c.from, c.to, trunk.x, stem == null ? -1 : stem.x,
                    trunk.entry, c.inlet, split, trunk.spans(y) != 0, stem != null && stem.split()));
        }
        return paths;
    }

    private TechnologyLoom() {}
}
