package io.github.tki_sor.veilmatics.simulation;

import java.util.Arrays;

/// One local, rolling window for an electrically paced workshop. One controller
/// can finish at most one batch per dispatch. Keep the exact delivery tick, not
/// the start time of a bucket, so inspecting between two dispatches is stable.
public final class MachineOutput {
    public static final int TICKS = 4 * Electrical.TICKS_PER_SECOND;
    private static final int SLOTS = TICKS / PowerWindow.TICKS;
    private static final int EMPTY = 0;

    private int itemId;
    private boolean wired;
    private long first, last = -1;
    private long[] at;
    private final byte[] units = new byte[SLOTS];
    private int next;

    /// A zero count is an observed machine step without a completed batch.
    /// Never call this for menu previews or neighbour checks.
    public void observe(long tick, int product, int count, boolean wired) {
        if (tick < 0 || product <= EMPTY || count < 0 || count > Byte.MAX_VALUE)
            throw new IllegalArgumentException("Invalid machine receipt");
        if (itemId != product || tick < last || tick - last >= TICKS) {
            itemId = product;
            first = tick;
            next = 0;
            Arrays.fill(units, (byte) 0);
        } else if (tick == last) {
            return;
        }
        last = tick;
        this.wired = wired;
        if (count == 0) return;
        if (at == null) at = new long[SLOTS];
        at[next] = tick;
        units[next] = (byte) count;
        next = (next + 1) % SLOTS;
    }

    public int itemId() { return itemId; }
    public boolean wired() { return wired; }

    /// No extrapolation from a fresh placement, a reloaded chunk or a changed product.
    public int sampleTicks(long now) {
        if (last < 0 || now < last || now - last >= TICKS) return 0;
        return (int) Math.min(TICKS, now - first + 1);
    }

    public int items(long now) { return recent(now, false); }
    public int batches(long now) { return recent(now, true); }

    private int recent(long now, boolean batches) {
        if (at == null || sampleTicks(now) == 0) return 0;
        int total = 0;
        for (int i = 0; i < SLOTS; ++i) {
            if (units[i] > 0 && now - at[i] < TICKS) total += batches ? 1 : units[i];
        }
        return total;
    }
}
