package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.research.ResearchBill;
import io.github.tki_sor.veilmatics.research.ResearchSupply;
import io.github.tki_sor.veilmatics.research.ResearchView;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.server.KitOrder;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/// Pencil marks belong to specific projects on this connection. An item
/// shared with a newly queued project never enlarges a mark implicitly.
/// This does not reserve stock, edit a work order or send any packet.
final class StudyMarks {
    private static final LinkedHashMap<Item, Set<String>> marks = new LinkedHashMap<>();
    private StudyMarks() {}
    static int count() { return marks.size(); }
    static void clear() { marks.clear(); }

    record Choice(Item item, List<String> projects) {
        boolean preview() { return projects.isEmpty(); }
        boolean full() { return !marks.containsKey(item) && marks.size() >= KitOrder.LINES; }
        boolean all() {
            var selected = marks.get(item);
            return selected != null && !preview() && selected.containsAll(projects);
        }
        boolean some() {
            var selected = marks.get(item);
            return selected != null && projects.stream().anyMatch(selected::contains);
        }
        void toggle(ResearchView view) {
            if (preview() || full() || TechTree.missingSource(item, view) != null) return;
            for (var id : projects) if (!live(view, id) || need(view, id, item).signum() == 0) return;
            var set = marks.computeIfAbsent(item, k -> new LinkedHashSet<>());
            if (all()) set.removeAll(projects);
            else set.addAll(projects);
            if (set.isEmpty()) marks.remove(item);
        }
    }

    private static boolean live(ResearchView view, String id) {
        return !view.known(id) && (id.equals(view.project()) || view.queue().contains(id));
    }

    static void refresh(ResearchView view) {
        marks.forEach((item, ids) -> ids.removeIf(id -> !live(view,id)
                || view.remaining(id,item).signum()==0));
        marks.entrySet().removeIf(entry -> entry.getValue().isEmpty());
    }

    private static BigInteger need(ResearchView view, String id, Item item) {
        var remaining = view.remaining(id,item);
        if (id.equals(view.project()))
            remaining = remaining.subtract(BigInteger.valueOf((long)view.active(item) + view.stocked(item)));
        return remaining.max(BigInteger.ZERO);
    }

    static @Nullable Choice choice(ResearchView view, ResearchBill bill, ResearchSupply.Line line) {
        var item = line.row().item();
        if (line.source()!=null || new KitOrder(item,1).catalogIndex()<0) return null;
        var ids = new ArrayList<String>();
        for (var id : bill.projects()) {
            if (need(view,id,item).signum() == 0) continue;
            if (!live(view,id)) return new Choice(item, List.of());
            ids.add(id);
        }
        return ids.isEmpty() ? null : new Choice(item,List.copyOf(ids));
    }

    /// Requote only selected project/material pairs, not the whole queue.
    /// In-transit deliveries stay visible but never count as paid samples.
    static @Nullable DocketStudy quote(ResearchView view) {
        if (marks.isEmpty()) return null;
        var due = new ArrayList<DocketStudy.Need>();
        var orders = new ArrayList<KitOrder>();
        var selected = new LinkedHashSet<String>();
        var limit = BigInteger.valueOf(KitOrder.AMOUNT);
        marks.forEach((item, ids) -> {
            if (TechTree.missingSource(item, view) != null) return;
            var total = BigInteger.ZERO;
            int approaching = 0;
            for (var id : ids) {
                if (!live(view,id)) continue;
                var n = need(view,id,item);
                if (n.signum() == 0) continue;
                selected.add(id);
                total = total.add(n);
                if (id.equals(view.project())) approaching = view.scheduled(item);
            }
            if (total.signum() == 0) return;
            int count = total.min(limit).intValueExact();
            orders.add(new KitOrder(item, count));
            due.add(new DocketStudy.Need(item,total,approaching,count));
        });
        if (orders.isEmpty()) return null;
        var topic = TechTree.find(selected.getFirst());
        return topic == null ? null : new DocketStudy(topic,List.copyOf(due),List.copyOf(orders),List.copyOf(selected));
    }
}
