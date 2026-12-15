package io.github.tki_sor.veilmatics.simulation;

import java.util.Arrays;

/// Directed, committed millibuckets. Volumes are not inferred from pipe occupancy and
/// never clamped to the size of one pump: several pumps can feed one trunk together.
public final class FlowReadings {
    public static final int HISTORY = ProcessWater.PUMP_TICKS / PowerWindow.TICKS;
    public static final int HOT = 1 << 20;
    private static final int MASK = 2 * HOT - 1;
    private static final int LIMIT = CircuitTrace.LIMIT;

    private FlowReadings() {}

    public static int address(int x, int y, int z, int toward, boolean lava) {
        int geometry = CircuitTrace.pack(x, y, z, toward, 1);
        return !CircuitTrace.valid(geometry) ? -1 : lava ? geometry : geometry & (HOT - 1);
    }

    public static boolean valid(int address) {
        return (address & ~MASK) == 0 && CircuitTrace.direction(address) < 6 && CircuitTrace.valid(address | HOT);
    }

    public static int route(long sample) { return (int) sample & MASK; }
    public static int amount(long sample) { return (int) (sample >>> 21); }
    public static boolean hot(int address) { return (address & HOT) != 0; }

    public static long measured(int address, int amountMb) {
        if (!valid(address) || amountMb <= 0) throw new IllegalArgumentException("Invalid hydraulic reading");
        return (long) amountMb << 21 | address;
    }

    /// Only while the pen is out. One reusable table per actual observer, no per-block listeners.
    public static final class Batch {
        private final long[] readings = new long[LIMIT];
        private final int[] table = new int[1024];
        private int count;
        public int size() { return count; }
        public long[] snapshot() { return Arrays.copyOf(readings, count); }
        public void clear() {
            if (count != 0) Arrays.fill(table, 0);
            count = 0;
        }

        public void add(int address, int amountMb) {
            if (!valid(address) || amountMb <= 0) return;
            int slot = address * 0x9e3779b9 >>> 22;
            while (table[slot] != 0) {
                int i = table[slot] - 1;
                if (route(readings[i]) == address) {
                    int sum = (int) Math.min(Integer.MAX_VALUE, (long) amount(readings[i]) + amountMb);
                    readings[i] = measured(address, sum);
                    return;
                }
                slot = slot + 1 & 1023;
            }
            if (count >= LIMIT) return;
            readings[count++] = measured(address, amountMb);
            table[slot] = count;
        }
    }

    /// Rolling four seconds aligned to server ticks. A dropped frame or two packets in the
    /// same client tick must not change the window. No time advances when the game is paused.
    public static final class Window {
        private final int[] volumes = new int[HISTORY];
        private final long[] validThrough = new long[HISTORY];

        public int read(long slotNow) {
            long total = 0;
            for (int i = 0; i < HISTORY; i++)
                if (validThrough[i] > slotNow) total += volumes[i];
            return (int) Math.min(Integer.MAX_VALUE, total);
        }

        public void record(long sampleSlot, int amount) {
            if (sampleSlot < 0 || amount <= 0) return;
            int i = Math.floorMod(sampleSlot, HISTORY);
            long expires = sampleSlot + HISTORY;
            if (validThrough[i] > expires) return;
            if (validThrough[i] != expires) volumes[i] = 0;
            validThrough[i] = expires;
            volumes[i] = (int) Math.min(Integer.MAX_VALUE, (long) volumes[i] + amount);
        }
    }

    /// A meter can sit on a trunk, a source or a terminal. Sum each side independently, then
    /// select the larger side in each half-second. A 1 B stroke split three ways is one bucket,
    /// not two. A later stroke in the opposite direction is a second real delivery.
    public static final class Section {
        private final long[] incoming = new long[HISTORY];
        private final long[] outgoing = new long[HISTORY];
        private long slot;

        public void begin(long slotNow) {
            slot = slotNow;
            Arrays.fill(incoming, 0);
            Arrays.fill(outgoing, 0);
        }

        public void include(Window source, boolean enters) {
            var bins = enters ? incoming : outgoing;
            for (int i = 0; i < HISTORY; i++) {
                long remaining = source.validThrough[i] - slot;
                if (remaining <= 0) continue;
                // Server clocks may lead by a tick at a boundary. Keep that measurement at the
                // right edge instead of wrapping it into a slot from four seconds ago.
                int column = (int) Math.min(HISTORY, remaining) - 1;
                bins[column] += source.volumes[i];
            }
        }

        public int volume() {
            long total = 0;
            for (int i = 0; i < HISTORY; i++) total += Math.max(incoming[i], outgoing[i]);
            return (int) Math.min(Integer.MAX_VALUE, total);
        }

        /// Newest at right. The little glasses share one fixed 1 B scale; only the graph clips.
        public int strip() {
            int columns = 0;
            for (int i = 0; i < HISTORY; i++) {
                long amount = Math.max(incoming[i], outgoing[i]);
                int level = (int) Math.min(10, Math.ceilDiv(amount * 10, ProcessWater.BUCKET_MB));
                columns |= level << (4 * i);
            }
            return columns;
        }
    }
}
