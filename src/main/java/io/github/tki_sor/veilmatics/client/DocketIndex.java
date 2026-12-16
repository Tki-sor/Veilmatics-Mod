package io.github.tki_sor.veilmatics.client;

import java.util.Locale;
import java.util.stream.IntStream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

/// Local-only lookup by translated display name or stable device id.
/// Re-index on a change of language or filter, not every render frame.
final class DocketIndex {
    private final ItemStack[] parts;
    private final String[] names;
    private int[] matches = {};
    private int page;
    private String input = "";
    private boolean editing;
    private static final int WIDTH = 12;

    DocketIndex(ItemStack[] parts) {
        this.parts = parts;
        names = new String[parts.length];
        refresh();
    }

    void refresh() {
        for (int i = 0; i < parts.length; i++) {
            String id = BuiltInRegistries.ITEM.getKey(parts[i].getItem()).getPath();
            names[i] = normalize(parts[i].getHoverName().getString() + " " + id);
        }
        query(input);
    }

    private static String normalize(String name) {
        return name.trim().toLowerCase(Locale.ROOT).replace('_', ' ').replace('-', ' ');
    }

    private void query(String value) {
        input = value;
        page = 0;
        if (input.isEmpty()) return;
        String[] tokens = normalize(input).split("\\s+");
        matches = IntStream.range(0, parts.length).filter(i -> {
            for (String token : tokens) if (!names[i].contains(token)) return false;
            return true;
        }).toArray();
    }

    void clear() { query(""); editing = false; }
    void start() { editing = true; }
    void finish() { editing = false; }
    String input() { return input; }
    boolean editing() { return editing; }
    boolean active() { return editing || filtered(); }
    boolean filtered() { return !input.isEmpty(); }
    void type(int code) {
        if (code == 8) {
            if (!input.isEmpty()) query(input.substring(0, input.offsetByCodePoints(input.length(), -1)));
        } else if (input.length() < 32 && (Character.isLetterOrDigit(code) || code == 32
                || code == '_' || code == '-')) {
            if (code != 32 || !input.isEmpty()) query(input + Character.toString(code));
        }
    }

    int page() { return page; }
    int pages() { return Math.ceilDiv(matches.length, WIDTH); }
    void turn(int step) { page = pages() == 0 ? 0 : Math.floorMod(page + step, pages()); }
    int id(int slot, int section) {
        if (filtered()) {
            int at = page * WIDTH + slot;
            return at < matches.length ? matches[at] : -1;
        }
        int at = section * WIDTH + slot;
        return at < parts.length ? at : -1;
    }
}
