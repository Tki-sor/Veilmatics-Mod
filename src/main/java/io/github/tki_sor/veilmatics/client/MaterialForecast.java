package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.KitQuote;
import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;

/// Price the standard docket, never a load-sensitive replenishment order.
/// Top-level products leave by the discharge port. Their surplus is distinct
/// from blanks kept on the input side for reuse by later lines on this roll.
record MaterialForecast(List<Material> inputs, int batches, int spare, int unknown,
                        List<Job> jobs, BigInteger cuts) {
    record Part(Item product, BigInteger amount) {}
    record Material(KitQuote.Choice options, BigInteger amount, List<Part> where) {}
    record Job(Item product, BigInteger batches, BigInteger output, BigInteger spare, List<Part> where) {
        boolean supplied() { return batches.signum() == 0; }
    }

    BigInteger energy() {
        return cuts.add(BigInteger.valueOf(batches)).multiply(BigInteger.valueOf(AssemblyClock.BATCH_J));
    }

    private static Material total(KitQuote.Choice options, Map<Item, BigInteger> uses) {
        var where = new ArrayList<Part>();
        var quantity = BigInteger.ZERO;
        for (var entry : uses.entrySet()) {
            quantity = quantity.add(entry.getValue());
            where.add(new Part(entry.getKey(), entry.getValue()));
        }
        return new Material(options, quantity, List.copyOf(where));
    }

    static MaterialForecast calculate(KitQuote quote, Inventory inventory, boolean unpack, int focus,
                                      boolean tooling, Set<Item> supplied) {
        Map<KitQuote.Choice, Map<Item, BigInteger>> needs = new LinkedHashMap<>();
        int batches = 0, spare = 0, unknown = 0;
        var rows = quote.bill().rows();
        for (int i = 0; i < rows.size(); i++) {
            var order = rows.get(i);
            if (focus >= 0 && order.catalogIndex() != focus) continue;
            int due = unpack ? Math.max(0, order.target() - order.count(inventory)) : order.target();
            if (due == 0) continue;
            var recipe = quote.formulas().get(i);
            if (recipe.yield() == 0) {
                unknown++;
                continue;
            }
            int count = Math.ceilDiv(due, recipe.yield());
            batches += count;
            spare += count * recipe.yield() - due;
            for (var entry : recipe.input())
                needs.computeIfAbsent(entry, ignored -> new LinkedHashMap<>())
                        .merge(order.item(), BigInteger.valueOf(count), BigInteger::add);
        }

        // The server sends higher-ranked dies first. Encounter each blank
        // only after its last consumer, round the pooled demand to whole
        // batches once, then show the operations in working order.
        var jobs = new ArrayList<Job>();
        var cuts = BigInteger.ZERO;
        if (tooling) for (var die : quote.tools()) {
            var part = new KitQuote.Choice(List.of(die.product()));
            var requests = needs.get(part);
            if (requests == null) continue;
            var order = total(part, requests);
            if (supplied.contains(die.product())) {
                jobs.add(new Job(die.product(), BigInteger.ZERO, order.amount(), BigInteger.ZERO, order.where()));
                continue;
            }
            needs.remove(part);
            var lot = BigInteger.valueOf(die.yield());
            var runs = order.amount().subtract(BigInteger.ONE).divide(lot).add(BigInteger.ONE);
            var made = lot.multiply(runs);
            cuts = cuts.add(runs);
            jobs.add(new Job(die.product(), runs, made, made.subtract(order.amount()), order.where()));
            for (var blank : die.blanks())
                needs.computeIfAbsent(blank, ignored -> new LinkedHashMap<>())
                        .merge(die.product(), runs, BigInteger::add);
        }
        var list = new ArrayList<Material>();
        needs.forEach((choice, uses) -> list.add(total(choice, uses)));
        return new MaterialForecast(List.copyOf(list), batches, spare, unknown, List.copyOf(jobs.reversed()), cuts);
    }
}
