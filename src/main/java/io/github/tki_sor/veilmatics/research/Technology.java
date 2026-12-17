package io.github.tki_sor.veilmatics.research;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;

/// Stable names identify a technology; sorting the graph never changes saves.
/// Costs describe one lot. Supplies can arrive in any order, not as a single craft.
public record Technology(String id, String field, List<String> prerequisites, List<Cost> costs,
                         int cycles, List<Item> unlocks, String preview, String milestone) {
    public record Cost(Item item, int count) {
        public Cost {
            if (count <= 0) throw new IllegalArgumentException("Nonpositive research cost");
        }
    }

    public Technology {
        prerequisites = List.copyOf(prerequisites);
        costs = List.copyOf(costs);
        unlocks = List.copyOf(unlocks);
        if (cycles <= 0 || costs.isEmpty() || unlocks.isEmpty()) {
            throw new IllegalArgumentException("Missing cost or output for " + id);
        }
    }

    public Component title() { return Component.translatable("tech.veilmatics." + id); }
    public Component description() { return Component.translatable("tech.veilmatics." + id + ".description"); }
    public static Component fieldTitle(String field) { return Component.translatable("tech.veilmatics.field." + field); }
}
