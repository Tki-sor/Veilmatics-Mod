package io.github.tki_sor.veilmatics.research;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/// An order sheet for the current project and the studies behind it. Read
/// only the shared ledger: opening this sheet never visits a loaded bench.
public record ResearchBill(List<String> projects, List<Row> rows, BigInteger joules) {
    public record Row(Item item, BigInteger remaining, int active, int stocked, BigInteger missing) {}

    private static final BigInteger SAMPLE = BigInteger.valueOf(ResearchView.SAMPLE_J);

    public ResearchBill {
        projects = List.copyOf(projects);
        rows = List.copyOf(rows);
    }

    /// A view changes on a delivery, a control change or a new instrument
    /// reading. It contains no level, player, inventory or rendering objects.
    private record Quote(ResearchView view, ResearchBill bill) {}
    private static volatile @Nullable Quote latest;

    public static ResearchBill of(ResearchView view) {
        var quote = latest;
        if (quote != null && quote.view == view) return quote.bill;
        var bill = sum(view);
        latest = new Quote(view, bill);
        return bill;
    }

    private static ResearchBill sum(ResearchView view) {
        var order = new LinkedHashSet<String>();
        if (!view.project().isEmpty()) order.add(view.project());
        order.addAll(view.queue());

        var pending = new ArrayList<String>();
        var totals = new LinkedHashMap<Item, BigInteger>();
        var currentDue = new LinkedHashMap<Item, BigInteger>();
        var energy = BigInteger.ZERO;
        for (var id : order) {
            var node = TechTree.find(id);
            if (node == null || view.known(id)) continue;
            boolean current = id.equals(view.project());
            var samples = BigInteger.ZERO;
            for (var cost : node.costs()) {
                var item = cost.item();
                var count = view.remaining(id, item);
                if (count.signum() == 0) continue;
                if (current) currentDue.put(item, count);
                totals.merge(item, count, BigInteger::add);
                samples = samples.add(count);
            }
            if (samples.signum() == 0) continue;
            pending.add(id);
            var work = samples.multiply(SAMPLE);
            if (current) work = work.subtract(BigInteger.valueOf(Math.max(0, view.inFlightJ()))).max(BigInteger.ZERO);
            energy = energy.add(work);
        }

        var rows = new ArrayList<Row>(totals.size());
        totals.forEach((item, count) -> {
            // A surplus on a stalled bench is not reserved for a future study.
            // Limit credit to the current order before combining shared costs.
            var due = currentDue.getOrDefault(item, BigInteger.ZERO);
            var active = credit(view.active(item), due);
            var stocked = credit(view.stocked(item), due.subtract(active));
            rows.add(new Row(item, count, active.intValueExact(), stocked.intValueExact(),
                    count.subtract(active).subtract(stocked)));
        });
        return new ResearchBill(pending, rows, energy);
    }

    private static BigInteger credit(int count, BigInteger due) {
        return BigInteger.valueOf(Math.max(0, count)).min(due);
    }
}
