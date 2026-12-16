package io.github.tki_sor.veilmatics.simulation;

/// Upper bound for automatic feeding of one recipe. A pocket takes one part per batch.
/// A channel may be dedicated to one pocket, filtered by item, or carry a mixture.
/// Capacities and results are in thousandths of an item per minute.
public final class FeedLimit {
    private FeedLimit() {}

    public record Channel(int capacity, int pockets) {}
    public record Limit(int ceiling, int channels, int pockets) {}

    /// For each subset of inlets, count the pockets which can ONLY be supplied
    /// by that subset. This includes both the whole feed and any shared feeder
    /// competing for multiple ingredients. Never assign a crate an inferred filter.
    public static Limit measure(int recipe, int batch, int rated, Channel... feeds) {
        if (recipe <= 0 || recipe > 511 || batch <= 0 || batch > 99 || rated < 0 || feeds.length > 6)
            throw new IllegalArgumentException("Feed dimensions");
        int all = (1 << feeds.length) - 1;
        var best = new Limit(rated, 0, 0);
        for (int cut = 0; cut <= all; cut++) {
            long capacity = 0;
            int exclusive = recipe;
            for (int i = 0; i < feeds.length; i++) {
                var feed = feeds[i];
                if (feed.capacity < 0) throw new IllegalArgumentException("Feed capacity");
                if ((cut & 1 << i) == 0) exclusive &= ~feed.pockets;
                else capacity += feed.capacity;
            }
            if (exclusive == 0) continue;
            long ceiling = Math.ceilDiv(capacity * batch, Integer.bitCount(exclusive));
            if (ceiling < best.ceiling) best = new Limit((int) ceiling, cut, exclusive);
            if (ceiling == 0) break;
        }
        return best;
    }
}
