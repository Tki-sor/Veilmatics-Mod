package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.KitOrder;
import io.github.tki_sor.veilmatics.server.ModuleNet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.world.item.Item;

/// An equipment slip is an absolute target, not a request for more items.
/// Never subtract carried parts twice or quietly discard a non-catalogue
/// shell. A folded drawing contains no coordinates or inventory snapshots.
final class ModulePacking {
    static final int MAX = 32;
    record Part(int id, int unit, int code) {
        Part {
            if (id <= 0 || unit <= 0 || unit > KitOrder.AMOUNT / MAX)
                throw new IllegalArgumentException("Invalid equipment line");
        }

        int count(int copies) {
            if (copies < 1 || copies > MAX) throw new IllegalArgumentException("Invalid run length");
            return unit * copies;
        }

        Item item() { return Item.byId(id); }
    }

    record Page(List<Part> entries, boolean bench) {
        Page {
            entries = List.copyOf(entries);
        }

        List<KitOrder> order(int copies) {
            if (!bench) return List.of();
            return entries.stream().map(p -> new KitOrder(p.item(), p.count(copies))).toList();
        }
    }

    final List<Page> pages;
    final int benchPages, handKinds, handCount, count;

    static ModulePacking from(ModuleNet.Report report) {
        return new ModulePacking(report.parts().stream().map(row ->
                new Part(row.item(), row.count(), new KitOrder(Item.byId(row.item()), row.count()).catalogIndex())).toList());
    }

    ModulePacking(List<Part> bill) {
        if (bill.isEmpty()) throw new IllegalArgumentException("No equipment");
        var bench = new ArrayList<Part>();
        var hand = new ArrayList<Part>();
        int total = 0;
        for (var p : bill) {
            (p.code() < 0 ? hand : bench).add(p);
            total = Math.addExact(total, p.unit());
        }
        count = total;
        bench.sort(Comparator.comparingInt(Part::code));
        var leaves = new ArrayList<Page>();
        append(leaves, bench, true);
        benchPages = leaves.size();
        handCount = hand.stream().mapToInt(Part::unit).sum();
        handKinds = hand.size();
        append(leaves, hand, false);
        pages = List.copyOf(leaves);
    }

    private static void append(ArrayList<Page> leaves, List<Part> items, boolean bench) {
        for (int i = 0; i < items.size(); i += KitOrder.LINES)
            leaves.add(new Page(items.subList(i, Math.min(items.size(), i + KitOrder.LINES)), bench));
    }
}
