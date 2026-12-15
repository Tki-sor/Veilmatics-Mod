package io.github.tki_sor.veilmatics.simulation.planning;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/// Back-solve a selected production route in units per second. Feed requirements
/// meet before rounding, even when two different consumers share one upstream bank.
public final class ProductionLine<T> {
    public record Process<T>(T product, int quantity, double seconds, Map<T, Integer> inputs,
                             Map<T, Integer> byproducts, Map<T, Integer> installed) {
        public Process {
            if (quantity <= 0 || seconds <= 0 || !Double.isFinite(seconds))
                throw new IllegalArgumentException("Invalid process output or duration");
            inputs = checked(inputs);
            byproducts = checked(byproducts);
            installed = checked(installed);
        }

        private static <T> Map<T, Integer> checked(Map<T, Integer> parts) {
            if (parts.values().stream().anyMatch(n -> n <= 0))
                throw new IllegalArgumentException("Expected positive quantities");
            return Map.copyOf(parts);
        }

        public double outputPerSecond() { return quantity / seconds; }
    }

    public record Bank<T>(Process<T> process, double requested, int needed, int count, boolean fixed,
                          double intensity) {
        public double capacity() { return count * process.outputPerSecond(); }
        public double ceiling() { return capacity() / intensity; }
        public boolean shortfall() { return needed > count; }
    }

    public record Lot<T>(Map<T, Long> batches, Map<T, Long> inputs, Map<T, Long> byproducts, Map<T, Long> surplus) {
        public Lot {
            batches = Map.copyOf(batches);
            inputs = Map.copyOf(inputs);
            byproducts = Map.copyOf(byproducts);
            surplus = Map.copyOf(surplus);
        }

        public long runs(T product) { return batches.getOrDefault(product, 0L); }

        /// Prior work consumed its inputs but its unspent remainder is still in the machines.
        public Lot<T> since(Lot<T> previous) {
            return new Lot<>(change(batches, previous.batches), change(inputs, previous.inputs),
                    change(byproducts, previous.byproducts), surplus);
        }

        private static <T> Map<T, Long> change(Map<T, Long> through, Map<T, Long> before) {
            if (before.isEmpty()) return through;
            var result = new HashMap<T, Long>();
            through.forEach((key, amount) -> {
                long delta = amount - before.getOrDefault(key, 0L);
                if (delta > 0) result.put(key, delta);
            });
            return result;
        }
    }

    public record Coverage<T>(long ready, Map<T, Long> next) {}

    public record Plan<T>(T product, double target, double capacity, Map<T, Bank<T>> banks,
                          Map<T, Double> external, Map<T, Double> byproducts, Map<T, Long> installed) {
        public Plan {
            banks = Collections.unmodifiableMap(new LinkedHashMap<>(banks));
            external = Map.copyOf(external);
            byproducts = Map.copyOf(byproducts);
            installed = Map.copyOf(installed);
        }

        public double delivered() { return Math.min(target, capacity); }
        public boolean meetsTarget() { return banks.values().stream().noneMatch(Bank::shortfall); }

        public double rate(T resource) {
            var bank = banks.get(resource);
            return bank != null ? bank.requested() : external.getOrDefault(resource, 0.0);
        }

        public double actual(double requested) { return target == 0 ? 0 : requested * delivered() / target; }

        public double cycles(T product) {
            var stage = banks.get(product);
            return stage == null ? 0 : actual(stage.requested()) / stage.process().quantity();
        }

        public double intake(T product, T input) {
            var stage = banks.get(product);
            return stage == null ? 0 : cycles(product) * stage.process().inputs().getOrDefault(input, 0);
        }

        public double utilization(Bank<T> bank) {
            return bank.capacity() == 0 ? 0 : Math.min(1, actual(bank.requested()) / bank.capacity());
        }

        public boolean limits(Bank<T> bank) {
            return Math.abs(bank.ceiling() - capacity) <= Math.ulp(capacity) * 8;
        }

        public Plan<T> stopped() { return new Plan<>(product, target, 0, banks, external, byproducts, installed); }

        /// Count complete batches for a finite order. A carry belongs to the line,
        /// not the player's inventory; do not pay for it a second time.
        public Lot<T> lot(long quantity) {
            if (quantity < 0) throw new IllegalArgumentException("Negative lot size");
            var need = new HashMap<T, Long>();
            var batches = new HashMap<T, Long>();
            var residues = new HashMap<T, Long>();
            var surplus = new HashMap<T, Long>();
            need.put(product, quantity);
            for (var bank : banks.values()) {
                var step = bank.process();
                long amount = need.getOrDefault(step.product(), 0L);
                need.remove(step.product());
                if (amount == 0) continue;
                long cycles = Math.ceilDiv(amount, step.quantity());
                batches.put(step.product(), cycles);
                long over = Math.multiplyExact(cycles, step.quantity()) - amount;
                if (over > 0) surplus.put(step.product(), over);
                add(need, step.inputs(), cycles);
                add(residues, step.byproducts(), cycles);
            }
            return new Lot<>(batches, need, residues, surplus);
        }

        public Coverage<T> coverage(long goal, Map<T, Long> stock) {
            long lo = 0, hi = goal;
            while (lo < hi) {
                long candidate = hi - (hi - lo) / 2;
                if (missing(candidate, stock).isEmpty()) lo = candidate;
                else hi = candidate - 1;
            }
            return new Coverage<>(lo, lo == goal ? Map.of() : missing(lo + 1, stock));
        }

        private Map<T, Long> missing(long quantity, Map<T, Long> stock) {
            var need = new HashMap<>(lot(quantity).inputs());
            installed.forEach((key, count) -> need.merge(key, count, Math::addExact));
            need.replaceAll((key, total) -> total - stock.getOrDefault(key, 0L));
            need.values().removeIf(amount -> amount <= 0);
            return Map.copyOf(need);
        }
    }

    private static <T> void add(Map<T, Long> to, Map<T, Integer> per, long runs) {
        if (runs == 0) return;
        per.forEach((part, n) -> to.merge(part, Math.multiplyExact(runs, n), Math::addExact));
    }

    private final T product;
    private final List<Process<T>> route;

    public ProductionLine(T product, List<Process<T>> recipes) {
        var index = new HashMap<T, Process<T>>();
        for (var step : recipes)
            if (index.put(step.product(), step) != null) throw new IllegalArgumentException("Ambiguous production route");
        if (!index.containsKey(product)) throw new IllegalArgumentException("No process for the requested output");
        var steps = new ArrayList<Process<T>>();
        visit(product, index, new HashSet<>(), new HashSet<>(), steps);
        this.product = product;
        this.route = List.copyOf(steps.reversed());
    }

    private static <T> void visit(T key, Map<T, Process<T>> index, Set<T> active, Set<T> done, List<Process<T>> steps) {
        var step = index.get(key);
        if (step == null || done.contains(key)) return;
        if (!active.add(key)) throw new IllegalArgumentException("Resolve recirculation before sizing a line");
        for (T input : step.inputs.keySet()) visit(input, index, active, done, steps);
        active.remove(key);
        done.add(key);
        steps.add(step);
    }

    public static long roundUp(double amount) {
        if (amount < 0 || !Double.isFinite(amount) || amount >= Long.MAX_VALUE)
            throw new IllegalArgumentException("Unrepresentable production order");
        return amount == 0 ? 0 : Math.max(1L, (long) Math.ceil(amount - Math.min(0.25, Math.ulp(amount) * 8)));
    }

    public Plan<T> size(double target, Map<T, Integer> fixed) {
        if (!Double.isFinite(target) || target < 0) throw new IllegalArgumentException("Invalid production rate");
        var need = new HashMap<T, Double>();
        var banks = new LinkedHashMap<T, Bank<T>>();
        var residues = new HashMap<T, Double>();
        var equipment = new HashMap<T, Long>();
        double capacity = Double.POSITIVE_INFINITY;
        need.put(product, 1d);
        for (var step : route) {
            double intensity = need.remove(step.product());
            double requested = intensity * target;
            int needed = Math.toIntExact(roundUp(requested / step.outputPerSecond()));
            int count = fixed.getOrDefault(step.product(), needed);
            if (count < 0) throw new IllegalArgumentException("Negative machine count");
            var bank = new Bank<>(step, requested, needed, count, fixed.containsKey(step.product()), intensity);
            capacity = Math.min(capacity, bank.ceiling());
            banks.put(step.product(), bank);
            step.inputs().forEach((part, amount) -> need.merge(part, intensity * amount / step.quantity(), Double::sum));
            step.byproducts().forEach((part, amount) -> residues.merge(part, requested * amount / step.quantity(), Double::sum));
            add(equipment, step.installed(), count);
        }
        need.replaceAll((part, amount) -> amount * target);
        if (Math.abs(capacity - target) <= Math.ulp(target) * 8) capacity = target;
        return new Plan<>(product, target, capacity, banks, need, residues, equipment);
    }
}
