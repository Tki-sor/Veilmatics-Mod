package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.KitQuote;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;

/// A one-level cutting list. Round each finished item to actual workbench
/// batches before merging identical input choices. Don't subtract the same
/// raw stack from several compatible alternatives, or count partial goods.
record MaterialForecast(List<Material> inputs, int batches, int spare, int unknown) {
    record Part(Item product, int amount) {}
    record Material(KitQuote.Choice options, int amount, List<Part> where) {}

    static MaterialForecast calculate(KitQuote quote, Inventory inventory, boolean unpack, int focus) {
        Map<KitQuote.Choice, Map<Item, Integer>> needs = new LinkedHashMap<>();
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
                needs.computeIfAbsent(entry, ignored -> new LinkedHashMap<>()).merge(order.item(), count, Integer::sum);
        }
        var list = new ArrayList<Material>();
        for (var group : needs.entrySet()) {
            var cuts = new ArrayList<Part>();
            int quantity = 0;
            for (var entry : group.getValue().entrySet()) {
                quantity += entry.getValue();
                cuts.add(new Part(entry.getKey(), entry.getValue()));
            }
            list.add(new Material(group.getKey(), quantity, List.copyOf(cuts)));
        }
        return new MaterialForecast(List.copyOf(list), batches, spare, unknown);
    }
}
