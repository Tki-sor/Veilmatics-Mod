package io.github.tki_sor.veilmatics.simulation;

import java.util.Arrays;

/// Directed, committed millibuckets. Volumes are not inferred from pipe occupancy and
/// never clamped to the size of one pump: several pumps can feed one trunk together.
public final class FlowReadings {
    public static final int HISTORY = ProcessWater.PUMP_TICKS / PowerWindow.TICKS;
    /// Face codes 0…5 are actual links. The two remaining codes are local:
    /// a capability exchanged liquid with the root pipe, not a seventh neighbour.
    public static final int TAP_IN = 6, TAP_OUT = 7;
    private static final int FACE_BITS = 7 << 17;
    public static final int HOT = 1 << 20;
    private static final int MASK = 2 * HOT - 1;
    private static final int LIMIT = CircuitTrace.LIMIT;

    private FlowReadings() {}

    public static int address(int x, int y, int z, int toward, boolean lava) {
        int geometry = CircuitTrace.pack(x, y, z, toward, 1);
        return !CircuitTrace.valid(geometry) ? -1 : lava ? geometry : geometry & (HOT - 1);
    }

    public static int tap(int x, int y, int z, boolean drawing, boolean lava) {
        int origin = address(x, y, z, 0, lava);
        return origin < 0 ? -1 : origin | (drawing ? TAP_OUT : TAP_IN) << 17;
    }

    public static boolean valid(int address) {
        return (address & ~MASK) == 0 && CircuitTrace.valid((address & ~FACE_BITS) | HOT);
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
        // One-based links: slot 0 holds head and tail. Keep addresses in order of
        // their LAST delivery: a branch can switch direction twice in a single
        // observation. An ordinary insertion-ordered batch would replay its first turn.
        private final short[] table = new short[1024];
        private final short[] before = new short[LIMIT + 1], after = new short[LIMIT + 1];
        private int count;
        private int partialChunks, xInChunk, zInChunk;
        private Priority priority;
        public boolean clipped() { return partialChunks != 0; }
        public int completeChunks() { return Coverage.ALL & ~partialChunks; }
        public int size() { return count; }
        public long[] snapshot() {
            long[] result = new long[count];
            int cursor = after[0];
            for (int i = 0; i < count; i++, cursor = after[cursor]) result[i] = readings[cursor - 1];
            return result;
        }

        private void append(short link) {
            before[link] = before[0];
            after[before[0]] = link;
            after[link] = 0;
            before[0] = link;
        }

        private void touch(short link) {
            if (link == before[0]) return;
            after[before[link]] = after[link];
            before[after[link]] = before[link];
            append(link);
        }

        public void clear() { clear(0, 0); }

        public void clear(int centreX, int centreZ) {
            if (count != 0) Arrays.fill(table, (short) 0);
            before[0] = after[0] = 0;
            count = partialChunks = 0;
            xInChunk = centreX & 15;
            zInChunk = centreZ & 15;
            if (priority != null) priority.clear();
        }

        private void missed(int address) {
            int dx = (xInChunk + CircuitTrace.dx(address)) >> 4;
            int dz = (zInChunk + CircuitTrace.dz(address)) >> 4;
            partialChunks |= Coverage.bit(dx, dz);
        }

        private int find(int address) {
            int slot = address * 0x9e3779b9 >>> 22;
            while (table[slot] != 0 && route(readings[table[slot] - 1]) != address) slot = slot + 1 & 1023;
            return slot;
        }

        public void add(int address, int amountMb) {
            if (!valid(address) || amountMb <= 0) return;
            int slot = find(address);
            short hit = table[slot];
            if (hit != 0) {
                long total = (long) amount(readings[hit - 1]) + amountMb;
                if (total > Integer.MAX_VALUE) missed(address);
                readings[hit - 1] = measured(address, (int) Math.min(Integer.MAX_VALUE, total));
                touch(hit);
            } else if (count < LIMIT) {
                readings[count++] = measured(address, amountMb);
                table[slot] = (short) count;
                append(table[slot]);
            } else {
                spill(address, amountMb);
            }
        }

        /// Keep nearby pipe joints on a crowded floor even if distant pumps ran first.
        /// Dropping a source only invalidates that chunk and its adjacent terminal faces.
        /// When capacity is exhausted the retained radius never grows again in this batch:
        /// no later partial volume can replace the first part of a dropped reading.
        private void spill(int address, int amountMb) {
            if (priority == null) priority = new Priority();
            if (priority.farthest < 0) {
                for (short link = 1; link <= count; link++)
                    priority.insert(link, CircuitTrace.distanceSquared(route(readings[link - 1])));
            }
            short link = priority.reserve(CircuitTrace.distanceSquared(address));
            if (link == 0) {
                missed(address);
                return;
            }
            int old = route(readings[link - 1]);
            missed(old);
            int gap = find(old);
            table[gap] = 0;
            // Repair only this collision chain. The delivery order uses stable link ids.
            for (int at = gap + 1 & 1023; table[at] != 0; at = at + 1 & 1023) {
                short displaced = table[at];
                table[at] = 0;
                table[find(route(readings[displaced - 1]))] = displaced;
            }
            table[find(address)] = link;
            readings[link - 1] = measured(address, amountMb);
            touch(link);
        }

        /// Built lazily only on the 385th distinct address. Distances are small integers;
        /// the cursor crosses each empty radius at most once per observation.
        private static final class Priority {
            private final short[] first = new short[CircuitTrace.RADIUS * CircuitTrace.RADIUS + 1];
            private final short[] next = new short[LIMIT + 1];
            private int farthest = -1;

            void clear() {
                if (farthest < 0) return;
                Arrays.fill(first, 0, farthest + 1, (short) 0);
                farthest = -1;
            }

            void insert(short link, int distance) {
                next[link] = first[distance];
                first[distance] = link;
                farthest = Math.max(farthest, distance);
            }

            short reserve(int distance) {
                if (distance >= farthest) return 0;
                short link = first[farthest];
                first[farthest] = next[link];
                insert(link, distance);
                while (first[farthest] == 0) farthest--;
                return link;
            }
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

    /// A receipt for each completed half-second. No delivery in a covered interval is
    /// a real zero. No packet, leaving the survey radius, or a clipped route table is not.
    /// The selected section can change between frames: keep the centres of all eight
    /// intervals rather than assuming that a player holding the pen stayed put.
    public static final class Coverage {
        /// A 30-block probe reaches at most two chunk boundaries in each direction.
        public static final int ALL = (1 << 25) - 1;
        private final long[] expires = new long[HISTORY];
        private final int[] cx = new int[HISTORY], cy = new int[HISTORY], cz = new int[HISTORY];
        private final int[] tracked = new int[HISTORY];
        private long latest = -1;

        public static int bit(int dx, int dz) {
            return dx < -2 || dx > 2 || dz < -2 || dz > 2 ? 0 : 1 << (dx + 2 + 5 * (dz + 2));
        }

        public void clear() {
            Arrays.fill(expires, 0);
            latest = -1;
        }

        public boolean receipt(long slot, int x, int y, int z, int chunks) {
            if (slot < 0 || slot <= latest || (chunks & ~ALL) != 0) return false;
            int i = Math.floorMod(slot, HISTORY);
            cx[i] = x;
            cy[i] = y;
            cz[i] = z;
            tracked[i] = chunks;
            expires[i] = slot + HISTORY;
            latest = slot;
            return true;
        }

        /// Do not turn a local LRU eviction into a zero in a supposedly complete window.
        public void lost(Window removed, int x, int z) {
            for (int i = 0; i < HISTORY; i++) {
                if (expires[i] == 0 || expires[i] != removed.validThrough[i]) continue;
                int dx = (x >> 4) - (cx[i] >> 4), dz = (z >> 4) - (cz[i] >> 4);
                tracked[i] &= ~bit(dx, dz);
            }
        }

        /// The newest packet can follow the local clock boundary by a tick, or lead it.
        /// Beyond one interval, let history age out even if delivery stopped altogether.
        public long slot(long clientSlot) {
            return latest >= 0 && Math.abs(clientSlot - latest) <= 1 ? latest : clientSlot;
        }

        public boolean complete(long slot, int x, int y, int z) {
            if (slot < 0 || slot != latest) return false;
            for (int i = 0; i < HISTORY; i++) {
                if (expires[i] <= slot || tracked[i] == 0) return false;
                int dx = x - cx[i], dy = y - cy[i], dz = z - cz[i];
                if (dx <= -CircuitTrace.RADIUS || dx >= CircuitTrace.RADIUS
                        || dz <= -CircuitTrace.RADIUS || dz >= CircuitTrace.RADIUS || dy < -15 || dy > 14) return false;
                // Either endpoint can be the source. Include the furthest adjacent
                // position in the encoded radius, not only the centre of the block.
                int far = Math.max(Math.abs(dy), Math.max(Math.abs(dx), Math.abs(dz)));
                if (dx*dx + dy*dy + dz*dz + 2*far + 1 > CircuitTrace.RADIUS * CircuitTrace.RADIUS) return false;
                if (tracked[i] == ALL) continue;
                int ox = cx[i] >> 4, oz = cz[i] >> 4;
                int chunkX = (x >> 4) - ox, chunkZ = (z >> 4) - oz;
                int required = bit(chunkX, chunkZ) | bit(((x - 1) >> 4) - ox, chunkZ)
                        | bit(((x + 1) >> 4) - ox, chunkZ) | bit(chunkX, ((z - 1) >> 4) - oz)
                        | bit(chunkX, ((z + 1) >> 4) - oz);
                if ((tracked[i] & required) != required) return false;
            }
            return true;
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

        /// A tank is an endpoint, not a cross-section. A refill and a draw may
        /// happen in the very same bin; report both without netting or hiding one.
        public int received() { return total(incoming); }
        public int released() { return total(outgoing); }

        private static int total(long[] bins) {
            long total = 0;
            for (long n : bins) total += n;
            return (int) Math.min(Integer.MAX_VALUE, total);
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
