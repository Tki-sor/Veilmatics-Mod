package io.github.tki_sor.veilmatics.simulation;

/// Port indices are straight, left, right, matching the splitter drum.
/// The age of the fire is measured in remaining strokes, so the emptier
/// boiler wins even if the whole-piece counts on both belts match.
public final class FuelPriority {
    public static final int CLOSED = Integer.MAX_VALUE;

    /// A kiln can keep just one spare piece for lighting its next batch.
    public static final int KINDLING = -1;

    private FuelPriority() {}

    /// Schedule only the pieces already on the common feed (including the
    /// far fork). The caller supplies scratch scores, not live inventories.
    /// The order of ties cannot affect the resulting minimum.
    public static int afterQueue(int[] stock, int queued, int batch) {
        for (int i = 0; ; ++i) {
            int outlet = choose(stock, 0);
            if (outlet < 0) return CLOSED;
            int score = stock[outlet];
            if (i >= queued) return score;
            stock[outlet] = score == KINDLING ? CLOSED : score + batch;
        }
    }

    /// Keep the mechanical cursor for equal stores. Closed or full branches
    /// get no coal; a refused route can be masked and selected again.
    public static int choose(int[] stock, int cursor) {
        int port = cursor;
        for (int i = 1; i < 3; ++i) {
            int next = (cursor + i) % 3;
            if (stock[next] < stock[port]) port = next;
        }
        return stock[port] == CLOSED ? -1 : port;
    }
}
