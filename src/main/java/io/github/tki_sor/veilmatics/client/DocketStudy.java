package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.research.ResearchView;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.research.Technology;
import io.github.tki_sor.veilmatics.server.KitOrder;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/// A pencilled suggestion, never an order to withdraw items. The default
/// is the active experiment. Only an explicit mark can include a queued one.
/// A dispatched sample is a forecast until it reaches the analyzer.
record DocketStudy(Technology project, List<Need> shortfall, List<KitOrder> order, List<String> marked) {
    boolean pinned() { return !marked.isEmpty(); }
    private static final BigInteger MAX = BigInteger.valueOf(KitOrder.AMOUNT);

    record Need(Item item, BigInteger units, int scheduled, int target) {
        boolean external() { return target == 0; }
        boolean capped() { return !external() && units.compareTo(MAX) > 0; }
    }

    static @Nullable DocketStudy read(ResearchView state) {
        var topic = TechTree.find(state.project());
        if (topic == null || state.known(topic.id())) return null;
        var due = new ArrayList<Need>();
        var orders = new ArrayList<KitOrder>();
        for (var sample : topic.costs()) {
            var item = sample.item();
            long onSite = (long) state.active(item) + state.stocked(item);
            var missing = state.remaining(topic.id(), item).subtract(BigInteger.valueOf(onSite));
            if (missing.signum() <= 0) continue;
            var row = new KitOrder(item, missing.min(MAX).intValueExact());
            boolean eligible = row.catalogIndex() >= 0 && orders.size() < KitOrder.LINES;
            if (eligible) orders.add(row);
            due.add(new Need(item, missing, state.scheduled(item), eligible ? row.target() : 0));
        }
        return orders.isEmpty() ? null : new DocketStudy(topic, List.copyOf(due), List.copyOf(orders), List.of());
    }

    int outside() { return shortfall.size() - order.size(); }
}
