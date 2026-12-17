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
