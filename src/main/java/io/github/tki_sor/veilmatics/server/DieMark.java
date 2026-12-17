package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// A drawing number is a reference, not a recipe. The server resolves it
/// against the live crafting book before quoting, picking or cutting. A
/// plain row (zero) leaves the station in charge, exactly as on older rolls.
record DieMark(int code, Identifier product, Identifier recipe) {
    private static final Map<Integer, DieMark> CODES;
    private static final Map<Identifier, List<DieMark>> BOOK;

    static {
        var codes = new LinkedHashMap<Integer, DieMark>();
        var book = new LinkedHashMap<Identifier, List<DieMark>>();
        // FORMS is append-only. The first pair for each product provides
        // its ordinary drawing; additional pairs expose only a new die.
        // Never renumber an existing slip when a later drawing is added.
        for (int i = 0; i < JigPattern.FORMS.size(); i++) {
            var form = JigPattern.FORMS.get(i);
            var item = form.product();
            int serial = 2 * i + 1;
            if (serial >= 255) throw new IllegalStateException("Work Order drawing list is full");
            var paths = book.computeIfAbsent(item, ignored -> new ArrayList<>());
            if (paths.isEmpty()) paths.add(new DieMark(serial, item, KitOrder.standard(item)));
            paths.add(new DieMark(serial + 1, item, form.recipe()));
        }
        for (var paths : book.values()) for (var mark : paths) codes.put(mark.code(), mark);
        book.replaceAll((item, paths) -> List.copyOf(paths));
        CODES = Map.copyOf(codes);
        BOOK = Map.copyOf(book);
    }

    static List<DieMark> forItem(Item item) {
        return BOOK.getOrDefault(BuiltInRegistries.ITEM.getKey(item), List.of());
    }

    static String label(int code) {
        if ((code & 1) != 0) return "standard";
        var mark = CODES.get(code);
        if (mark == null) return "shop";
        String path = mark.recipe().getPath();
        int tag = path.indexOf("_from_");
        return tag < 0 ? "shop" : path.substring(tag + "_from_".length());
    }

    static boolean valid(Item item, int code) {
        var mark = CODES.get(code);
        return mark != null && mark.product().equals(BuiltInRegistries.ITEM.getKey(item));
    }

    static @Nullable KitOrder decode(int code, int count) {
        var mark = CODES.get(code);
        if (mark == null || count <= 0) return null;
        var part = BuiltInRegistries.ITEM.getOptional(mark.product()).orElse(Items.AIR);
        if (part == Items.AIR) return null;
        var row = new KitOrder(part, count, code);
        return row.catalogIndex() < 0 ? null : row;
    }

    static @Nullable JigPattern resolve(ServerLevel level, KitOrder line) {
        var mark = CODES.get(line.tool());
        if (mark == null || !valid(line.item(), mark.code())) return null;
        if (mark.recipe().equals(KitOrder.standard(mark.product())))
            return JigPattern.find(level, line.item(), null);
        return JigPattern.named(level, line.item(), mark.recipe());
    }
}
