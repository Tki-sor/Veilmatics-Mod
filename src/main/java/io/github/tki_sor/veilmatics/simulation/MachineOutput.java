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
    private int next, consecutive;

    /// A zero count is an observed machine step without a completed batch.
    /// Never call this for menu previews or neighbour checks.
    public void observe(long tick, int product, int count, boolean wired) {
        if (tick < 0 || product <= EMPTY || count < 0 || count > Byte.MAX_VALUE)
            throw new IllegalArgumentException("Invalid machine receipt");
        if (itemId != product || tick < last || tick - last >= TICKS) {
            itemId = product;
            first = tick;
            next = consecutive = 0;
            Arrays.fill(units, (byte) 0);
        } else if (tick == last) {
            return;
        }
        if (this.wired != wired) interrupt();
        last = tick;
        this.wired = wired;
        if (count == 0) return;
        if (at == null) at = new long[SLOTS];
        at[next] = tick;
        units[next] = (byte) count;
        consecutive = Math.min(SLOTS, consecutive + 1);
        next = (next + 1) % SLOTS;
    }

    public long lastStepTick() { return last; }
    public int itemId() { return itemId; }
    public boolean wired() { return wired; }

    /// No extrapolation from a fresh placement, a reloaded chunk or a changed product.
    public int sampleTicks(long now) {
        if (last < 0 || now < last || now - last >= TICKS) return 0;
        return (int) Math.min(TICKS, now - first + 1);
    }

    public int items(long now) { return recent(now, false); }
    public int batches(long now) { return recent(now, true); }

    /// Invalidate cadence without erasing units that really entered the outlet.
    public void interrupt() { consecutive = 0; }

    /// A press delivering every 60 ticks alternates between one and two sheets in
    /// a rolling 80-tick window. Neither 15 nor 30/min is its observed pace. Use up
    /// to four completed, comparable intervals, not the position of the window edge.
    /// Zero means no defensible cadence; the caller can still report actual receipts.
    public int milliItemsPerMinute(long now) {
        if (consecutive < 2 || at == null || sampleTicks(now) == 0) return 0;
        int index = (next + SLOTS - 1) % SLOTS;
        long newest = at[index], oldest = newest;
        int quantity = units[index], cycles = 0;
        for (int n = 1; n < consecutive && n <= 4; n++) {
            index = (index + SLOTS - 1) % SLOTS;
            long period = oldest - at[index];
            /// A slow line can keep working for longer than the receipt window.
            /// observe() already retires a silent line, interrupt() a stopped one.
            if (period < PowerWindow.TICKS || units[index] != quantity) break;
            // Do not average the previous drive or batch rhythm into a speed change.
            if (cycles != 0 && Math.abs(period * cycles - (newest - oldest)) > cycles * PowerWindow.TICKS / 2) break;
            oldest = at[index];
            cycles++;
        }
        if (cycles == 0) return 0;
        long elapsed = newest - oldest;
        // A missed handoff retires the live speed even if the entry is still in history.
        if (now - newest > Math.ceilDiv(elapsed, cycles) + PowerWindow.TICKS / 2) return 0;
        long unitsPerMinute = (long) quantity * cycles * Electrical.TICKS_PER_SECOND * 60 * 1_000;
        return (int) ((unitsPerMinute + elapsed / 2) / elapsed);
    }

    private int recent(long now, boolean batches) {
        if (at == null || sampleTicks(now) == 0) return 0;
        int total = 0;
        for (int i = 0; i < SLOTS; ++i) {
            if (units[i] > 0 && now - at[i] < TICKS) total += batches ? 1 : units[i];
        }
        return total;
    }
}
