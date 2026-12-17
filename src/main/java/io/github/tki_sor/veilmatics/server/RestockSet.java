package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// One printed construction sheet stored as *targets*, not a signed order or
/// an inventory. The slowest line is the kit's physical availability; a pile
/// of spare belts cannot hide the missing motor of the next production bay.
final class RestockSet {
    private static final int SLOTS = 27;
    private final KitDocketItem.Bill bill;
    private final int sets, ceiling;

    private RestockSet(KitDocketItem.Bill bill, int sets, int ceiling) {
        this.bill = bill;
        this.sets = sets;
        this.ceiling = ceiling;
    }

    int sets() { return sets; }
    KitDocketItem.Bill bill() { return bill; }

    private static int slots(List<KitOrder> rows, int n) {
        int boxes = 0;
        for (var row : rows) {
            int width = Math.min(64, row.item().getDefaultInstance().getMaxStackSize());
            if (width < 1 || row.target() > SLOTS * width / n) return SLOTS + 1;
            boxes += Math.ceilDiv(row.target() * n, width);
        }
        return boxes;
    }

    static @Nullable RestockSet from(KitDocketItem.Bill ticket, int sets) {
        if (sets < 1 || sets > RestockGaugeEntity.LIMIT) return null;
        var rows = new ArrayList<KitOrder>(ticket.rows().size());
        for (var row : ticket.rows()) {
            if (CraneManifest.article(row.item().getDefaultInstance()) != row.item()) return null;
            // A manufacturing instruction belongs to the die, never a bin.
            rows.add(new KitOrder(row.item(), row.target()));
        }
        if (slots(rows, sets) > SLOTS) return null;
        int low = sets, high = RestockGaugeEntity.LIMIT;
        while (low < high) {
            int mid = (low + high + 1) / 2;
            if (slots(rows, mid) > SLOTS) high = mid - 1;
            else low = mid;
        }
        return new RestockSet(new KitDocketItem.Bill(rows), sets, low);
    }

    RestockSet next() {
        int n = sets == ceiling ? 1 : sets < 4 ? sets + 1 : Math.min(ceiling, sets * 2);
        return new RestockSet(bill, n, ceiling);
    }

    int floor(Item part) {
        for (var line : bill.rows()) if (line.item() == part) return line.target() * sets;
        return 0;
    }

    void merge(Map<Item, Integer> goals, Item filter) {
        for (var line : bill.rows()) if (filter == Items.AIR || filter == line.item())
            goals.merge(line.item(), line.target() * sets, Math::max);
    }

    ModuleRule.Note layout() {
        var goals = new ArrayList<Integer>();
        goals.add(sets);
        for (var line : bill.rows()) goals.add(line.target());
        return new ModuleRule.Note(goals, bill.rows().stream().map(row -> BuiltInRegistries.ITEM.getKey(row.item())).toList());
    }

    static @Nullable RestockSet read(ModuleRule.Note note) {
        if (note.ids().isEmpty() || note.ids().size() > KitOrder.LINES
                || note.numbers().size() != note.ids().size() + 1) return null;
        var rows = new ArrayList<KitOrder>();
        for (int i = 0; i < note.ids().size(); i++) {
            var item = BuiltInRegistries.ITEM.getOptional(note.ids().get(i)).orElse(Items.AIR);
            var row = new KitOrder(item, note.numbers().get(i + 1));
            if (row.button() < 0 || !rows.isEmpty() && row.catalogIndex() <= rows.getLast().catalogIndex()) return null;
            rows.add(row);
        }
        return from(new KitDocketItem.Bill(rows), note.numbers().getFirst());
    }
}
