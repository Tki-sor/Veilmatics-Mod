package io.github.tki_sor.veilmatics.simulation;

/// One sightline along a physical service walk. A mast may face several
/// semaphores at the same bay. A ten-second manual look selects an exact
/// bay and socket, never an index that could silently refer to a new alarm.
public final class SightLane {
    public static final int RANGE = 12, HOLD_TICKS = Electrical.TICKS_PER_SECOND * 10;
    public static final int TOP = 0, UNDER = 1, PORT = 2, STARBOARD = 3, END = 4;
    // Four taps at each bay, or one terminal mast instead of the last bay.
    private final int[] alarms = new int[4 * RANGE];
    private int used, posts;
    private boolean incomplete;
    private int held = -1;
    private long until;

    /// A lamp number is a public comparator strength from the line mast.
    /// Distances are in blocks. Zero denotes an idle, folded direction.
    public record Face(int blocks, int socket, int lamp, int matches, int posts, boolean partial, boolean held) {
        public static final Face EMPTY = new Face(0, 0, 0, 0, 0, false, false);
        public boolean raised() { return blocks > 0; }
        public int packed() {
            return blocks | socket << 4 | lamp << 7 | matches << 11 | posts << 17
                    | (partial ? 1 << 23 : 0) | (held ? 1 << 24 : 0);
        }
        public static Face read(int data) {
            int n = data & 15, socket = data >>> 4 & 7, color = data >>> 7 & 15;
            int matches = data >>> 11 & 63, posts = data >>> 17 & 63;
            if (n > RANGE || socket > END || matches > posts || posts > RANGE * 4
                    || (matches > 0) != (n > 0) || (color > 0) != (n > 0)) return EMPTY;
            return new Face(n, socket, color, matches, posts, (data & 1 << 23) != 0, (data & 1 << 24) != 0);
        }
    }

    public void begin() { used = posts = 0; incomplete = false; }
    public void partial() { incomplete = true; }
    public void release() { until = 0; held = -1; }

    /// Restore a reviewed physical contact in a replay. face() validates
    /// it against the same active alarm list and hold time as the real dial.
    public void look(int blocks, int socket, long tick) {
        if (blocks < 1 || blocks > RANGE || socket < TOP || socket > END) {
            release();
            return;
        }
        held = blocks | socket << 4;
        until = tick + HOLD_TICKS;
    }

    public void observe(int blocks, int socket, int lamp, boolean selected) {
        if (blocks < 1 || blocks > RANGE || socket < TOP || socket > END || posts == alarms.length) return;
        posts++;
        if (lamp <= 0 || lamp > 15) { incomplete = true; return; }
        if (selected) alarms[used++] = blocks | socket << 4 | lamp << 7;
    }

    public Face face(long tick, boolean step) {
        if (used == 0) {
            release();
            return new Face(0, 0, 0, 0, posts, incomplete, false);
        }
        int index = 0;
        if (held >= 0) {
            if (tick >= until || tick < until - HOLD_TICKS) release();
            else {
                while (index < used && (alarms[index] & 127) != held) index++;
                if (index == used) { release(); index = 0; }
            }
        }
        if (step) {
            index = (index + 1) % used;
            held = alarms[index] & 127;
            until = tick + HOLD_TICKS;
        }
        int target = alarms[index];
        return new Face(target & 15, target >>> 4 & 7, target >>> 7, used, posts, incomplete, held >= 0);
    }
}
