package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import org.jspecify.annotations.Nullable;

/// Missing parts for one actual clamp, never the total of a long order.
/// Prefer parts already in the factory over new freight. If a preassembly
/// head can fill a gap, pool all uses of the same blank before rounding to
/// complete lots. The stock arm offers real items, not an arbitrary tag icon.
record AssemblyCosts(Map<Item, Integer> parts, int shortfall, int count, int cuts, int staged) {
    static final AssemblyCosts READY = new AssemblyCosts(Map.of(), 0, 0, 0, 0);

    boolean betterThan(@Nullable AssemblyCosts prior) {
        if (prior == null || count == 0) return true;
        if (prior.count == 0) return false;
        // A route we can complete beats a shorter route stuck on one
        // unobtainable part. Ties retain the operator's drawing order.
        if (shortfall == 0 || prior.shortfall == 0) {
            if (shortfall != prior.shortfall) return shortfall == 0;
        } else {
            // A nearly complete coil motor still needs its shaft. Do
            // not ask the cable line for two extra leads just because
            // a different, much emptier winding accepts more of them.
            int fill = Long.compare((long) shortfall * (prior.count + prior.staged),
                    (long) prior.shortfall * (count + staged));
            if (fill != 0) return fill < 0;
        }
        return count < prior.count || count == prior.count && cuts < prior.cuts;
    }

    static @Nullable AssemblyCosts quote(ServerLevel level, JigPattern die, PickSheet.Survey stock,
                                        Map<Item, Integer> offer, boolean tooling) {
        var held = die.quote(level, stock);
        if (!held.valid()) return null;
        if (held.missing() == 0) return READY;
        var plan = tooling ? new PreassemblyPlan(level, held) : null;
        // If the local shop can already make its own parts, do not send
        // a duplicate blank just because the supplier has one on the shelf.
        if (plan != null && plan.next(die) != null) return READY;
        var need = new LinkedHashMap<Item, Integer>();
        var proof = new ArrayList<>(held.stacks());
        for (int i = 0; i < PickSheet.AREA; i++) if ((held.missing() & 1 << i) != 0) {
            Item item = held.icons()[i];
            if (die.interchangeable(i)) {
                for (var entry : offer.entrySet()) {
                    if (entry.getValue() > need.getOrDefault(entry.getKey(), 0)
                            && die.fits(i, entry.getKey().getDefaultInstance())) {
                        item = entry.getKey();
                        break;
                    }
                }
            }
            if (item == Items.AIR || item == die.product()) return null;
            proof.set(i, new ItemStack(item));
            need.merge(item, 1, Integer::sum);
        }
        if (die.proof(level, CraftingInput.of(3, 3, proof)).isEmpty()) return null;
        var price = expand(need, held, offer, plan, 0);
        int staged = 0;
        for (var part : held.stacks()) if (!part.isEmpty()) ++staged;
        return new AssemblyCosts(price.parts, price.shortfall, price.count, price.cuts, staged);
    }

    private static AssemblyCosts expand(Map<Item, Integer> need, PickSheet.Ticket held,
                                        Map<Item, Integer> offer, @Nullable PreassemblyPlan plan, int cuts) {
        Item next = Items.AIR;
        int missing = 0, count = 0, rank = 0;
        for (var row : need.entrySet()) {
            int due = row.getValue();
            if (due <= 0) continue;
            count += due;
            int absent = due - offer.getOrDefault(row.getKey(), 0);
            if (absent <= 0) continue;
            missing += absent;
            if (plan == null) continue;
            int candidate = PreassemblyPlan.rank(row.getKey());
            if (candidate > rank && !plan.tools(row.getKey()).isEmpty()) {
                rank = candidate;
                next = row.getKey();
            }
        }
        if (count == 0) return READY;
        var best = new AssemblyCosts(need, missing, count, cuts, 0);
        if (plan == null || rank == 0) return best;
        for (var die : plan.tools(next)) {
            int available = offer.getOrDefault(next, 0);
            int batches = Math.ceilDiv(need.get(next) - available, die.amount());
            var branch = new LinkedHashMap<>(need);
            if (available > 0) branch.put(next, available);
            else branch.remove(next);
            for (int i = 0; i < PickSheet.AREA; ++i) {
                Item blank = die.icon(i);
                if (blank != Items.AIR) branch.put(blank, branch.computeIfAbsent(blank,
                        item -> -held.spare(item)) + batches);
            }
            var candidate = expand(branch, held, offer, plan, cuts + batches);
            if (candidate.betterThan(best)) best = candidate;
        }
        return best;
    }
}
