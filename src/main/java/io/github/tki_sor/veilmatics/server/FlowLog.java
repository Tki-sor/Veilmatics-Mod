package io.github.tki_sor.veilmatics.server;

/// A lazily allocated four-second ledger of committed movement. Never serialized or ticked.
final class FlowLog {
    private static final int BINS = 16, STEP = 5;
    private final long[] times = new long[BINS];
    private final int[] incoming = new int[BINS], outgoing = new int[BINS];
    // Only the live display uses this, never a source of work or persistent state.
    long boilerFeedAt = -1;
    long cooledAt = -1;
    int returnedMb;

    void note(long gameTime, int delta) {
        long bin = gameTime / STEP;
        int index = (int) bin & (BINS - 1);
        if (times[index] != bin) {
            incoming[index] = outgoing[index] = 0;
            times[index] = bin;
        }
        if (delta > 0) incoming[index] += delta;
        else outgoing[index] -= delta;
    }
    int recent(long gameTime, boolean intake) {
        long last = gameTime / STEP;
        int amount = 0;
        var bins = intake ? incoming : outgoing;
        for (int i = 0; i < BINS; i++)
            if (times[i] <= last && times[i] > last - BINS) amount += bins[i];
        return amount;
    }
}
