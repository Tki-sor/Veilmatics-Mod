package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.KitOrder;
import io.github.tki_sor.veilmatics.server.SiteCaseItem;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;

/// A removable pencil sheet. The order on screen follows the player's clicks;
/// only committing converts those rows into the stable order of printed codes.
final class DocketLayout {
    private static final int HISTORY = 24;
    private final LinkedHashMap<Integer, Integer> lines = new LinkedHashMap<>();
    private final Map<Integer, Integer> tools = new LinkedHashMap<>();
    private record State(LinkedHashMap<Integer, Integer> lines, Map<Integer, Integer> tools, int selected) {}
    private final ArrayDeque<State> undo = new ArrayDeque<>();
    private int selected;
    private boolean typing;

    DocketLayout(List<KitOrder> source) {
        for (var row : source) {
            lines.put(row.catalogIndex(), row.target());
            if (row.tool() != 0) tools.put(row.catalogIndex(), row.tool());
        }
        if (!lines.isEmpty()) selected = lines.firstEntry().getKey();
    }

    int tool(int id) { return tools.getOrDefault(id, 0); }

    void stamp(int id, int code) {
        if (!lines.containsKey(id) || code == tool(id)) return;
        checkpoint();
        if (code == 0) tools.remove(id);
        else tools.put(id, code);
        select(id);
    }

    int quantity(int id) { return lines.getOrDefault(id, 0); }
    int selected() { return selected; }
    int size() { return lines.size(); }
    int total() {
        int count = 0;
        for (int value : lines.values()) count += value;
        return count;
    }
    int cases() { return Math.ceilDiv(total(), SiteCaseItem.LIMIT); }
    int at(int index) {
        for (int id : lines.keySet()) if (index-- == 0) return id;
        return -1;
    }

    boolean full(int id) { return lines.size() >= KitOrder.LINES && !lines.containsKey(id); }
    boolean typing() { return typing; }
    boolean canUndo() { return !undo.isEmpty(); }

    void select(int id) {
        selected = id;
        typing = false;
    }

    private void checkpoint() {
        if (undo.size() == HISTORY) undo.removeFirst();
        undo.addLast(new State(new LinkedHashMap<>(lines), Map.copyOf(tools), selected));
    }

    boolean fits(List<KitOrder> bill) {
        int occupied = size();
        for (var line : bill) {
            int id = line.catalogIndex();
            if (id < 0 || !lines.containsKey(id) && ++occupied > KitOrder.LINES) return false;
        }
        return true;
    }

    boolean covers(List<KitOrder> bill) {
        for (var line : bill) if (quantity(line.catalogIndex()) < line.target()) return false;
        return true;
    }

    /// These are target quantities, not a request for a second copy of
    /// every line. Keep larger targets and undo the entire edit in one step.
    boolean include(List<KitOrder> bill) {
        if (!fits(bill) || covers(bill)) return false;
        checkpoint();
        int focus = -1;
        for (var line : bill) {
            int id = line.catalogIndex();
            if (quantity(id) >= line.target()) continue;
            if (focus < 0) focus = id;
            lines.put(id, line.target());
        }
        select(focus);
        return true;
    }

    void undo() {
        if (!canUndo()) return;
        var last = undo.removeLast();
        lines.clear();
        lines.putAll(last.lines());
        tools.clear();
        tools.putAll(last.tools());
        select(last.selected());
    }

    void clear() {
        if (lines.isEmpty()) return;
        checkpoint();
        lines.clear();
        tools.clear();
        typing = false;
    }

    void change(int id, int delta) {
        select(id);
        set(Math.clamp(quantity(id) + delta, 0, KitOrder.AMOUNT));
    }

    void digit(int d) {
        if (full(selected)) return;
        int before = quantity(selected);
        int after = d < 0 ? before / 10 : typing ? before * 10 + d : d;
        if (after > KitOrder.AMOUNT) return;
        if (!typing && after == before) checkpoint();
        set(after);
        typing = true;
    }

    private void set(int value) {
        if (value == quantity(selected) || (value > 0 && full(selected))) return;
        if (!typing) checkpoint(); // a sequence of typed digits is a single undo
        if (value == 0) {
            lines.remove(selected);
            tools.remove(selected);
        } else lines.put(selected, value);
    }

    List<KitOrder> seal() {
        Map<Item, Integer> needs = new LinkedHashMap<>();
        lines.forEach((id, count) -> needs.put(KitOrder.catalog(id), count));
        return KitOrder.forEquipment(needs).stream()
                .map(row -> new KitOrder(row.item(), row.target(), tool(row.catalogIndex()))).toList();
    }
}
