package io.github.tki_sor.veilmatics.research;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/// One prerequisite walk for quoted work, queued work and saved routes.
/// The bundled catalogue rejects unknown, duplicate and cyclic edges when
/// it builds the index. Preserve its declared order at each fork.
public final class ResearchRoute {
    private ResearchRoute() {}

    public static List<String> to(Technology target, Predicate<String> covered) {
        var path = new LinkedHashSet<String>();
        include(target, covered, path);
        return List.copyOf(path);
    }

    public static void include(Technology target, Predicate<String> covered, Set<String> path) {
        if (covered.test(target.id()) || path.contains(target.id())) return;
        for (var id : target.prerequisites()) {
            var parent = TechTree.find(id);
            if (parent == null) throw new IllegalStateException("Unknown research dependency " + id);
            include(parent, covered, path);
        }
        path.add(target.id());
    }

    /// Both ends of the legal drag range are defined by the nearest
    /// direct edge. The queue is topological, so transitive requirements
    /// must lie even farther away. Never interrupt a running analyzer.
    public static int limit(List<String> queue, String id, int direction) {
        int at = queue.indexOf(id);
        var node = TechTree.find(id);
        if (at < 0 || node == null || Math.abs(direction) != 1) return -1;
        for (int next = at + direction; next >= 0 && next < queue.size(); next += direction) {
            var other = TechTree.find(queue.get(next));
            if (other == null || (direction < 0 ? node.prerequisites().contains(other.id())
                    : other.prerequisites().contains(id))) break;
            at = next;
        }
        return at;
    }

    /// Preview the same transitive removal as the server's queue pruning.
    /// A join with other, valid inputs still loses the removed prerequisite.
    public static List<String> affected(List<String> queue, String id) {
        var lost = new LinkedHashSet<String>();
        for (var step : queue) {
            var node = TechTree.find(step);
            if (step.equals(id) || node != null && node.prerequisites().stream().anyMatch(lost::contains))
                lost.add(step);
        }
        return List.copyOf(lost);
    }

    /// The ledger keeps a topological queue. An adjacent swap changes
    /// exactly one precedence relationship, so only that edge can break.
    public static boolean movable(List<String> queue, String id, int delta) {
        if (delta != -1 && delta != 1) return false;
        int at = queue.indexOf(id);
        if (at < 0 || at + delta < 0 || at + delta >= queue.size()) return false;
        int first = Math.min(at, at + delta);
        String before = queue.get(first);
        var after = TechTree.find(queue.get(first + 1));
        return after != null && TechTree.find(before) != null && !after.prerequisites().contains(before);
    }
}
