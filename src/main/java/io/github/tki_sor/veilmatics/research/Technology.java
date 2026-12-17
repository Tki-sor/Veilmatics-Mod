package io.github.tki_sor.veilmatics.research;

import java.math.BigInteger;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;

/// Stable names identify a technology; sorting the graph never changes saves.
/// Ingredient counts are totals, not stack sizes. Expand each lot once, when
/// loading the catalogue, rather than on every frame or every analyzer tick.
public final class Technology {
    public record Cost(Item item, BigInteger total) {
        public Cost {
            if (total.signum() <= 0) throw new IllegalArgumentException("Nonpositive research cost");
        }
    }

    private final String id, field, preview, milestone;
    private final int lane, rank, column;
    private final List<String> prerequisites;
    private final List<Cost> costs;
    private final List<Item> unlocks;
    private final BigInteger samples, joules;

    Technology(String id, String field, int lane, int rank, int column, List<String> prerequisites, List<Cost> costs,
               List<Item> unlocks, String preview, String milestone) {
        this.id = id;
        this.field = field;
        this.lane = lane;
        if (rank < 0 || rank > 2) throw new IllegalArgumentException("Unknown research rank: " + id);
        this.rank = rank;
        this.column = column;
        this.preview = preview;
        this.milestone = milestone;
        this.prerequisites = List.copyOf(prerequisites);
        this.costs = List.copyOf(costs);
        this.unlocks = List.copyOf(unlocks);
        if (costs.isEmpty() || unlocks.isEmpty() || costs.stream().map(Cost::item).distinct().count() != costs.size()) {
            throw new IllegalArgumentException("Missing or ambiguous cost or output for " + id);
        }
        samples = costs.stream().map(Cost::total).reduce(BigInteger.ZERO, BigInteger::add);
        joules = samples.multiply(BigInteger.valueOf(ResearchView.SAMPLE_J));
    }

    public String id() { return id; }
    public String field() { return field; }
    public int lane() { return lane; }
    /// Visual prominence only. Research never costs more because its icon is larger.
    public int rank() { return rank; }
    /// Minimum chart column, not a research tier. Dependencies may push a node farther right.
    public int column() { return column; }
    public String preview() { return preview; }
    public String milestone() { return milestone; }
    public List<String> prerequisites() { return prerequisites; }
    public List<Cost> costs() { return costs; }
    public List<Item> unlocks() { return unlocks; }
    public BigInteger samples() { return samples; }
    public BigInteger joules() { return joules; }

    public BigInteger samples(Item item) {
        for (var cost : costs) if (cost.item() == item) return cost.total();
        return BigInteger.ZERO;
    }

    public Component title() { return Component.translatable("tech.veilmatics." + id); }
    public Component description() { return Component.translatable("tech.veilmatics." + id + ".description"); }
    public static Component fieldTitle(String field) { return Component.translatable("tech.veilmatics.field." + field); }
}
