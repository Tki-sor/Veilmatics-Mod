package io.github.tki_sor.veilmatics.research;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/// An order sheet for the current project and the studies behind it. Read
/// only the shared ledger: opening this sheet never visits a loaded bench.
public record ResearchBill(List<String> projects, List<Row> rows, BigInteger joules,
                           @Nullable BigInteger estimatedSeconds) {
    public record Row(Item item, BigInteger remaining, int active, int stocked, BigInteger missing) {}

    private static final BigInteger SAMPLE = BigInteger.valueOf(ResearchView.SAMPLE_J);

    public ResearchBill {
        projects = List.copyOf(projects);
        rows = List.copyOf(rows);
    }

    /// A view changes on a delivery, a control change or a new instrument
    /// reading. It contains no level, player, inventory or rendering objects.
    public record Step(String id, @Nullable BigInteger seconds, @Nullable BigInteger cumulative) {}
    private record Quote(ResearchView view, ResearchBill bill, List<Step> steps) {}
    private static volatile @Nullable Quote latest;
    private record Detail(ResearchView view, String id, ResearchBill bill) {}
    private static volatile @Nullable Detail detail;

    /// Price the selected technology on its own, excluding prerequisite
    /// research. The estimate reflects measured production, not a nominal lab.
    public static ResearchBill single(ResearchView view, String id) {
        var previous = detail;
        if (previous != null && previous.view == view && previous.id.equals(id)) return previous.bill;
        var bill = sum(view, List.of(id));
        detail = new Detail(view, id, bill);
        return bill;
    }


    public static ResearchBill of(ResearchView view) { return schedule(view).bill; }

    public static List<Step> timeline(ResearchView view) { return schedule(view).steps; }

    private static Quote schedule(ResearchView view) {
        var quote = latest;
        if (quote != null && quote.view == view) return quote;
        var order = new LinkedHashSet<String>();
        if (!view.project().isEmpty()) order.add(view.project());
        order.addAll(view.queue());
        var steps = new ArrayList<Step>(order.size());
        var bill = sum(view, order, steps);
        var result = new Quote(view, bill, List.copyOf(steps));
        latest = result;
        return result;
    }

    private record Plan(ResearchView view, String target, ResearchBill full, ResearchBill extra) {}
    private static volatile @Nullable Plan selected;

    /// The selected route includes its existing commitments, but never
    /// charges for unrelated orders the player already has in progress.
    public static ResearchBill plan(ResearchView view, String target) { return quote(view, target).full; }

    /// Only the work added after the current queue. Neither quote edits it.
    public static ResearchBill append(ResearchView view, String target) { return quote(view, target).extra; }

    public static boolean movable(ResearchView view, String id, int delta) {
        return ResearchRoute.movable(view.queue(), id, delta);
    }

    private static Plan quote(ResearchView view, String target) {
        var previous = selected;
        if (previous != null && previous.view == view && previous.target.equals(target)) return previous;
        var end = TechTree.find(target);
        var mastered = new HashSet<>(view.book().known());
        var path = end == null ? List.<String>of() : ResearchRoute.to(end, mastered::contains);
        var full = sum(view, path);
        var waiting = new HashSet<>(view.queue());
        waiting.add(view.project());
        var added = path.stream().filter(id -> !waiting.contains(id)).toList();
        var result = new Plan(view, target, full, added.size() == path.size() ? full : sum(view, added));
        selected = result;
        return result;
    }

    private static ResearchBill sum(ResearchView view, Iterable<String> order) {
        return sum(view, order, null);
    }

    private static ResearchBill sum(ResearchView view, Iterable<String> order, @Nullable List<Step> steps) {
        var pending = new ArrayList<String>();
        var totals = new LinkedHashMap<Item, BigInteger>();
        var currentDue = new LinkedHashMap<Item, BigInteger>();
        var energy = BigInteger.ZERO;
        var span = BigInteger.ZERO;
        var scale = ResearchClock.secondScale(view.watts());
        var lanes = BigInteger.valueOf(Math.max(1, view.busy()));
        boolean measured = view.status() == ResearchView.Status.WORKING && view.busy() > 0
                && view.watts() > 0; // Empty neighbours do not invalidate an active lab's measured rate.
        boolean unknownPrefix = false;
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
            var partial = current ? BigInteger.valueOf(Math.max(0, view.inFlightJ())).min(work) : BigInteger.ZERO;
            energy = energy.add(work.subtract(partial));
            if (measured && (!current || view.meter().lastSlideTicks() != ResearchClock.UNKNOWN)) {
                // The next project starts only after the last occupied wave.
                // Round once at each cumulative mark, never add rounded times.
                var movableWork = current ? partial.subtract(BigInteger.valueOf(view.meter().idleCreditJ())).max(BigInteger.ZERO)
                        : BigInteger.ZERO;
                var duration = ResearchClock.duration(waveBudget(view, samples, lanes).subtract(movableWork),
                        view.watts(), current ? view.meter().lastSlideTicks() : 0, samples.equals(lanes));
                span = span.add(duration);
                if (steps != null) {
                    steps.add(new Step(id, ceil(duration, scale), unknownPrefix ? null : ceil(span, scale)));
                }
            } else {
                unknownPrefix = true;
                if (steps != null) steps.add(new Step(id, null, null));
            }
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
        BigInteger seconds = energy.signum() == 0 ? BigInteger.ZERO
                : measured && !unknownPrefix ? ceil(span, scale) : null;
        return new ResearchBill(pending, rows, energy, seconds);
    }

    /// Model complete mixed-power waves without iterating over the samples.
    /// In the first second only dual-fed stations finish a slide; in the
    /// second all finish one. One sample never gets split across two benches.
    /// Fall back to measured mean throughput during brownouts and partial loads.
    private static BigInteger waveBudget(ResearchView view, BigInteger samples, BigInteger lanes) {
        long watts = view.watts();
        long slow = (long) view.busy() * ResearchView.ANALYZER_W;
        if (watts > slow && watts < 2 * slow && watts == view.demandW()
                && watts % ResearchView.ANALYZER_W == 0) {
            long perWave = watts / ResearchView.ANALYZER_W;
            long fast = perWave - view.busy();
            var cycles = samples.divideAndRemainder(BigInteger.valueOf(perWave));
            long tail = cycles[1].longValueExact();
            var seconds = cycles[0].shiftLeft(1).add(BigInteger.valueOf(tail == 0 ? 0 : tail <= fast ? 1 : 2));
            return seconds.multiply(BigInteger.valueOf(watts));
        }
        return ceil(samples, lanes).multiply(lanes).multiply(SAMPLE);
    }

    private static BigInteger ceil(BigInteger value, BigInteger divisor) {
        return value.add(divisor).subtract(BigInteger.ONE).divide(divisor);
    }

    private static BigInteger credit(int count, BigInteger due) {
        return BigInteger.valueOf(Math.max(0, count)).min(due);
    }
}
