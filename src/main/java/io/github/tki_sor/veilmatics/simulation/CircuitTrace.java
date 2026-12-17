package io.github.tki_sor.veilmatics.simulation;

import java.util.Arrays;

/// One four-byte sample describes a directed adjacent connection and the actual joules
/// delivered over half a second. No inventory or topology outside the observed area is sent.
public final class CircuitTrace {
    public static final int LIMIT = 384;
    public static final int RADIUS = 30;
    private static final int MASK = (1 << 20) - 1;

    private CircuitTrace() {}

    /// Only for the transient HUD graph, never converted back to a world
    /// position. Flipping the top X bit moves a key 2^25 cells away; a
    /// single 30-block survey cannot contain that other physical cell.
    public static long lowerLane(long position) {
        return position ^ Long.MIN_VALUE;
    }

    /// Keep a measured transfer at the edge of the loaded world, but never
    /// connect two faces through an unknown block. Keys 1–6 in the high X
    /// nibble are separate from both the surface (0) and bridge (8) lanes.
    public static long boundaryPort(long position, int face) {
        return position ^ ((face + 1L) << 60);
    }

    /// A local id is only meaningful at one block. Keep the six low bits of
    /// each axis unmodified: all vertices in a 61-wide sweep are then unique.
    /// The high X nibble 7 distinguishes these keys from boundaries and bridges.
    public static long channel(long position, int id) {
        if (id <= 0) return id == 0 ? position : lowerLane(position);
        return position ^ (7L << 60) ^ ((long) (id & 0x7fff) << 44) ^ ((long) (id >>> 15) << 18);
    }

    public static int pack(int x, int y, int z, int direction, int joules) {
        if (x < -32 || x > 31 || y < -16 || y > 15 || z < -32 || z > 31
                || direction < 0 || direction > 5 || joules < 1 || joules > PowerWindow.LINE_J) return 0;
        return (x & 63) | (z & 63) << 6 | (y & 31) << 12 | direction << 17 | joules << 20;
    }

    /// Direction six is a deficit at the machine itself, not a wire. Block faces remain 0…5.
    public static int deficit(int x, int y, int z, int missingJ) {
        int node = pack(x, y, z, 0, missingJ);
        return node == 0 ? 0 : node | 6 << 17;
    }

    public static boolean deficient(int sample) {
        return direction(sample) == 6;
    }

    public static int dx(int sample) { return sample << 26 >> 26; }
    public static int dz(int sample) { return sample << 20 >> 26; }
    public static int dy(int sample) { return sample << 15 >> 27; }
    public static int direction(int sample) { return sample >>> 17 & 7; }
    public static int joules(int sample) { return sample >>> 20; }
    public static int watts(int sample) { return joules(sample) * Electrical.TICKS_PER_SECOND / PowerWindow.TICKS; }

    public static boolean valid(int sample) {
        return direction(sample) <= 6 && joules(sample) > 0 && joules(sample) <= PowerWindow.LINE_J
                && distanceSquared(sample) <= RADIUS * RADIUS;
    }

    static int distanceSquared(int sample) {
        int x = dx(sample), y = dy(sample), z = dz(sample);
        return x*x + y*y + z*z;
    }

    /// Eight observed half-second readings for one selected point, oldest at the low end.
    /// Camera frames never count as samples. A gap is not evidence of zero consumption.
    public static final class Trend {
        private boolean active;
        private long key, serial, time;
        private int strip;

        public void clear() {
            active = false;
            strip = 0;
        }

        public int read(long position, long sweep, long tick, int watts) {
            if (active && key == position && serial == sweep) return strip;
            if (!active || key != position || sweep != serial + 1 || tick < time || tick - time > PowerWindow.TICKS + 4)
                strip = 0;
            key = position;
            serial = sweep;
            time = tick;
            active = true;
            int height = watts <= 0 ? 0 : Math.clamp(Math.round(10F * watts / Electrical.CABLE_W), 1, 10);
            strip = strip >>> 4 | height << 28;
            return strip;
        }
    }

    /// Only allocate for a player inspecting a live circuit. Index by address to merge branches
    /// and keep the closest lines when a large factory exceeds the per-observer packet budget.
    public static final class Batch {
        private static final long[] NO_CHANNELS = new long[0];
        private final int[] entries = new int[LIMIT];
        private final long[] endpoints = new long[LIMIT];
        private final int[] table = new int[1024];
        private int count;
        private int furthest;
        private int maxDistance = -1;

        public void clear() {
            if (count == 0) return;
            Arrays.fill(table, 0);
            count = 0;
            maxDistance = -1;
        }

        public int size() { return count; }
        public int[] snapshot() { return Arrays.copyOf(entries, count); }

        public long[] endpoints() {
            for (int i = 0; i < count; ++i)
                if (endpoints[i] != 0) return Arrays.copyOf(endpoints, count);
            return NO_CHANNELS;
        }

        private int find(int sample, long pair) {
            int address = sample & MASK;
            int slot = (address ^ ((int) pair ^ Integer.rotateLeft((int) (pair >>> 32), 15)) * 0x7FEB352D) * 0x9E3779B9 >>> 22;
            while (table[slot] != 0 && ((entries[table[slot] - 1] & MASK) != address
                    || endpoints[table[slot] - 1] != pair))
                slot = (slot + 1) & (table.length - 1);
            return slot;
        }

        public void add(int sample) { add(sample, 0, 0); }

        public void add(int sample, int from, int to) {
            if (!valid(sample) || from < 0 || to < 0) return;
            long pair = (long) from << 32 | to;
            int distance = distanceSquared(sample);
            if (count == LIMIT && distance > maxDistance) return;
            int slot = find(sample, pair);
            if (table[slot] != 0) {
                int i = table[slot] - 1;
                int sum = Math.min(PowerWindow.LINE_J, joules(entries[i]) + joules(sample));
                entries[i] = (sample & MASK) | sum << 20;
                return;
            }
            if (count == LIMIT) {
                if (distance == maxDistance) return;
                removeLast();
                slot = find(sample, pair);
            }
            endpoints[count] = pair;
            entries[count++] = sample;
            table[slot] = count;
            if (distance > maxDistance) {
                furthest = count - 1;
                maxDistance = distance;
            }
        }

        private void removeLast() {
            int removed = find(entries[furthest], endpoints[furthest]);
            table[removed] = 0;
            for (int p = (removed + 1) & (table.length - 1); table[p] != 0; p = (p + 1) & (table.length - 1)) {
                int origin = table[p];
                table[p] = 0;
                table[find(entries[origin - 1], endpoints[origin - 1])] = origin;
            }
            if (furthest != --count) {
                table[find(entries[count], endpoints[count])] = furthest + 1;
                endpoints[furthest] = endpoints[count];
                entries[furthest] = entries[count];
            }
            maxDistance = -1;
            for (int i = 0; i < count; i++) {
                int distance = distanceSquared(entries[i]);
                if (distance > maxDistance) {
                    furthest = i;
                    maxDistance = distance;
                }
            }
        }
    }
}
