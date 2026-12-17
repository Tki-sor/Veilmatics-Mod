package io.github.tki_sor.veilmatics.research;

import com.google.gson.Gson;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/// Read the same bundled catalogue on both sides after item registration. A
/// missing or ambiguous node must never silently make a recipe public.
public final class TechTree {
    private TechTree() {}

    private record Row(String id, String field, @Nullable String lane, int rank, int column,
                       List<String> needs, Map<String, BigInteger> cost,
                       BigInteger cycles, List<String> unlocks, String preview, String milestone) {}
    private record Tree(List<String> fields, @Nullable List<String> lanes, List<Row> nodes) {}
    private record Index(List<String> fields, List<Technology> order, Map<String, Technology> ids,
                         Map<Item, Technology> products) {}

    private static final class Data {
        static final Index TREE = load();
    }

    public static List<Technology> all() { return Data.TREE.order(); }
    public static List<String> fields() { return Data.TREE.fields(); }
    public static @Nullable Technology find(String id) { return Data.TREE.ids().get(id); }
    public static @Nullable Technology forItem(Item item) { return Data.TREE.products().get(item); }

    public static boolean ready(Technology technology, Predicate<String> known) {
        for (String id : technology.prerequisites()) if (!known.test(id)) return false;
        return true;
    }

    private static Index load() {
        String path = "/data/" + Veilmatics.MOD_ID + "/research/tree.json";
        try (var source = TechTree.class.getResourceAsStream(path)) {
            if (source == null) throw new IllegalStateException("Missing " + path);
            var data = new Gson().fromJson(new InputStreamReader(source, StandardCharsets.UTF_8), Tree.class);
            // Chart order need not be menu order. An extension that adds a
            // field without updating the drawing still gets its own lane.
            var lanes = data.lanes() == null ? new ArrayList<String>() : new ArrayList<>(data.lanes());
            if (!data.fields().containsAll(lanes) || lanes.stream().distinct().count() != lanes.size()) {
                throw new IllegalStateException("Unknown or repeated research lane");
            }
            for (var field : data.fields()) if (!lanes.contains(field)) lanes.add(field);
            Map<String, Technology> ids = new LinkedHashMap<>();
            Map<Item, Technology> products = new HashMap<>();
            for (Row row : data.nodes()) {
                if (!row.id().matches("[a-z][a-z0-9_]{0,47}") || !data.fields().contains(row.field())
                        || ids.containsKey(row.id()) || !ids.keySet().containsAll(row.needs())
                        || row.needs().stream().distinct().count() != row.needs().size()) {
                    throw new IllegalStateException("Invalid or out-of-order technology: " + row.id());
                }
                if (row.cycles().signum() <= 0) throw new IllegalStateException("Invalid cycle count: " + row.id());
                var costs = new ArrayList<Technology.Cost>();
                row.cost().forEach((key, amount) ->
                        costs.add(new Technology.Cost(item(key), amount.multiply(row.cycles()))));
                int lane = lanes.indexOf(row.lane() == null ? row.field() : row.lane());
                if (lane < 0) throw new IllegalStateException("Unknown research lane: " + row.lane());
                if (row.column() < 0 || row.column() >= data.nodes().size()) {
                    throw new IllegalStateException("Invalid research column: " + row.id());
                }
                var tech = new Technology(row.id(), row.field(), lane, row.rank(), row.column(), row.needs(), costs,
                        row.unlocks().stream().map(TechTree::item).toList(),
                        row.preview() != null ? row.preview() : row.unlocks().getFirst(),
                        row.milestone() != null ? row.milestone() : "");
                ids.put(row.id(), tech);
                for (var item : tech.unlocks()) {
                    if (products.put(item, tech) != null) {
                        throw new IllegalStateException("Duplicate unlock: " + BuiltInRegistries.ITEM.getKey(item));
                    }
                }
            }
            if (data.fields().stream().distinct().count() != data.fields().size()
                    || data.fields().stream().anyMatch(f -> ids.values().stream().noneMatch(t -> t.field().equals(f)))) {
                throw new IllegalStateException("Duplicate or empty research field");
            }
            return new Index(List.copyOf(data.fields()), List.copyOf(ids.values()), Map.copyOf(ids), Map.copyOf(products));
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read " + path, exception);
        }
    }

    private static Item item(String name) {
        var id = name.contains(":") ? Identifier.parse(name) : Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name);
        return BuiltInRegistries.ITEM.getOptional(id).orElseThrow(() -> new IllegalStateException("No research item " + id));
    }
}
