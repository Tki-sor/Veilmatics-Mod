package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/// A limited public reading, not the contents of a container. Extra copies,
/// custom stacks and unrelated stock never appear in the sight glass.
public record RestockReceipt(int sets, List<Row> rows, int limiting, boolean tight) {
    public record Row(Item item, int target, int received, int due) {
        public int gap() { return target - received - due; }
    }

    public RestockReceipt {
        rows = List.copyOf(rows);
    }

    public Row focus() { return rows.get(limiting); }
    public int ready() { return focus().received * sets / focus().target; }

    public static RestockReceipt of(int sets, List<Row> rows, boolean tight) {
        // Compare fractions, not counts: 23 of 48 belts is further behind
        // than a pair of motors out of three. Ties favor an unsent line.
        int index = 0;
        for (int i = 1; i < rows.size(); i++) {
            var line = rows.get(i);
            var low = rows.get(index);
            int delta = line.received * low.target - low.received * line.target;
            if (delta < 0 || delta == 0 && low.gap() == 0 && line.gap() > 0) index = i;
        }
        return new RestockReceipt(sets, rows, index, tight);
    }

    static RestockReceipt read(RestockSet set, Map<Item, Integer> gaps,
            @Nullable Container bin, @Nullable AssemblyArrivals road) {
        var rows = new ArrayList<Row>();
        boolean tight = false;
        for (var line : set.bill().rows()) {
            var part = line.item();
            int goal = line.target() * set.sets();
            int have = goal - gaps.get(part);
            int due = road == null ? 0 : Math.clamp(road.waiting(part), 0, goal - have);
            if (bin != null && road != null && have + due < goal && road.room(bin, part) == 0) tight = true;
            rows.add(new Row(part, goal, have, due));
        }
        return of(set.sets(), rows, tight);
    }

    /// Two words per line, at most twelve. Each count fits eleven bits
    /// (the full 27-slot barrel holds at most 1728 identical loose parts).
    int[] pack() {
        int[] words = new int[1 + rows.size() * 2];
        words[0] = tight ? -sets : sets;
        int i = 1;
        for (var row : rows) {
            words[i++] = new KitOrder(row.item, row.target).button();
            words[i++] = row.received | row.due << 11;
        }
        return words;
    }

    static @Nullable RestockReceipt unpack(int[] words) {
        if (words.length < 3 || words.length > 1 + KitOrder.LINES * 2 || words.length % 2 != 1) return null;
        int sets = Math.abs(words[0]);
        if (sets < 1 || sets > RestockGaugeEntity.LIMIT) return null;
        var rows = new ArrayList<Row>();
        for (int i = 1; i < words.length; i += 2) {
            var part = KitOrder.parse(words[i]);
            int have = words[i + 1] & 2047, due = words[i + 1] >>> 11;
            if (part == null || part.target() > 1728 || part.target() % sets != 0 || have + due > part.target()) return null;
            rows.add(new Row(part.item(), part.target(), have, due));
        }
        return of(sets, rows, words[0] < 0);
    }
}
